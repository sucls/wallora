package com.cycads.app.wallora.storage.admin;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.storage.StorageProperties;
import com.cycads.app.wallora.storage.StorageRuntime;
import com.cycads.app.wallora.storage.config.StorageSettings;
import com.cycads.app.wallora.storage.config.StorageSettingsRepository;
import com.cycads.app.wallora.storage.s3.S3Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StorageSyncServiceTest {

    private static final S3Properties EMPTY_S3 = new S3Properties("", "auto", "", "", "", true);

    private static StorageRuntime runtime(StorageProperties storage, StorageSettings settings) {
        StorageSettingsRepository repo = mock(StorageSettingsRepository.class);
        AtomicReference<StorageSettings> state = new AtomicReference<>(settings);
        when(repo.findById(StorageSettings.SINGLETON_ID)).thenAnswer(inv -> Optional.ofNullable(state.get()));
        when(repo.save(any(StorageSettings.class))).thenAnswer(inv -> {
            StorageSettings saved = inv.getArgument(0);
            state.set(saved);
            return saved;
        });
        return new StorageRuntime(storage, EMPTY_S3, repo);
    }

    private static StorageRuntime configuredS3Runtime(StorageProperties storage) {
        StorageSettings settings = StorageSettings.singleton();
        settings.updateS3("https://acc.r2.cloudflarestorage.com", "auto",
                "wallora", "AKIA1234567890", "secret-value", true);
        return runtime(storage, settings);
    }

    @Test
    void inventoryCountsOnlyImagesAndRawPrefixes(@TempDir Path dir) throws IOException {
        write(dir, "images/local-ai/abc/original.jpg", 100);
        write(dir, "images/unsplash/1/original.jpg", 50);
        write(dir, "raw/unsplash/1.json", 10);
        write(dir, "seed/ai/anime-01.jpg", 999);
        write(dir, "README.txt", 5);
        StorageProperties storage = new StorageProperties("local", dir.toString(), "test-secret-0123456789", 900);
        StorageSyncService service = new StorageSyncService(storage, runtime(storage, null));

        StorageInventory inventory = service.inventory();

        assertThat(inventory.provider()).isEqualTo("local");
        assertThat(inventory.localObjects()).isEqualTo(3);
        assertThat(inventory.localBytes()).isEqualTo(160);
        assertThat(inventory.imageObjects()).isEqualTo(2);
        assertThat(inventory.imageBytes()).isEqualTo(150);
        assertThat(inventory.rawObjects()).isEqualTo(1);
        assertThat(inventory.rawBytes()).isEqualTo(10);
        assertThat(inventory.s3().configured()).isFalse();
        assertThat(inventory.s3().secretKeyConfigured()).isFalse();
    }

    @Test
    void inventoryMasksAccessKeyAndReportsConfigured() {
        StorageProperties storage = new StorageProperties("local", "missing-dir-" + System.nanoTime(), "s", 900);
        StorageSyncService service = new StorageSyncService(storage, configuredS3Runtime(storage));

        StorageInventory inventory = service.inventory();

        assertThat(inventory.localObjects()).isZero();
        assertThat(inventory.s3().configured()).isTrue();
        assertThat(inventory.s3().accessKeyHint()).isEqualTo("AKIA****");
        assertThat(inventory.s3().bucket()).isEqualTo("wallora");
        assertThat(inventory.s3().accessKeyConfigured()).isTrue();
        assertThat(inventory.s3().secretKeyConfigured()).isTrue();
    }

    @Test
    void syncWithoutS3ConfigFailsFast() {
        StorageProperties storage = new StorageProperties("local", ".", "s", 900);
        StorageSyncService service = new StorageSyncService(storage, runtime(storage, null));

        assertThatThrownBy(() -> service.syncToS3(false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("尚未配置");
        assertThat(service.probe().reachable()).isFalse();
        assertThat(service.probe().message()).contains("尚未配置");
    }

    @Test
    void syncOnMissingLocalRootReturnsFailureList() {
        StorageProperties storage = new StorageProperties("local", "missing-dir-" + System.nanoTime(), "s", 900);
        StorageSyncService service = new StorageSyncService(storage, configuredS3Runtime(storage));

        SyncReport report = service.syncToS3(false);

        assertThat(report.scanned()).isZero();
        assertThat(report.failures()).singleElement().asString().contains("本地存储目录不存在");
    }

    @Test
    void savesConfigKeepsOmittedSecretsAndSwitchesProviderRuntime() {
        StorageProperties storage = new StorageProperties("local", "missing-dir-" + System.nanoTime(), "s", 900);
        StorageSyncService service = new StorageSyncService(storage, runtime(storage, null));

        StorageInventory saved = service.saveS3Config(new StorageRuntime.S3ConfigUpdate(
                "https://acc.r2.cloudflarestorage.com", "auto", "wallora", "AKIA1234567890", "secret-value", true));
        assertThat(saved.provider()).isEqualTo("local");
        assertThat(saved.s3().configured()).isTrue();
        assertThat(saved.s3().accessKeyHint()).isEqualTo("AKIA****");

        StorageInventory updated = service.saveS3Config(new StorageRuntime.S3ConfigUpdate(
                "https://acc.r2.cloudflarestorage.com", "auto", "wallora-2", null, null, true));
        assertThat(updated.s3().bucket()).isEqualTo("wallora-2");
        assertThat(updated.s3().accessKeyConfigured()).isTrue();
        assertThat(updated.s3().secretKeyConfigured()).isTrue();

        assertThatThrownBy(() -> service.saveS3Config(new StorageRuntime.S3ConfigUpdate(
                "ftp://bad", "auto", "wallora", null, null, true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("S3 Endpoint");

        StorageInventory switched = service.switchProvider("local");
        assertThat(switched.provider()).isEqualTo("local");
        assertThatThrownBy(() -> service.switchProvider("oss"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仅支持 local / s3");
    }

    private static void write(Path root, String relative, int bytes) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[bytes]);
    }
}
