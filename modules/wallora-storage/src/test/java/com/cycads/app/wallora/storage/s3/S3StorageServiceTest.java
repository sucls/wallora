package com.cycads.app.wallora.storage.s3;

import com.cycads.app.wallora.storage.StorageProperties;
import com.cycads.app.wallora.storage.StorageRuntime;
import com.cycads.app.wallora.storage.config.StorageSettings;
import com.cycads.app.wallora.storage.config.StorageSettingsRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class S3StorageServiceTest {

    private static final StorageProperties STORAGE =
            new StorageProperties("s3", "unused", "test-secret-0123456789", 900);
    private static final S3Properties EMPTY_ENV =
            new S3Properties("", "auto", "", "", "", true);

    private static StorageRuntime runtime(StorageSettings settings) {
        StorageSettingsRepository repo = mock(StorageSettingsRepository.class);
        AtomicReference<StorageSettings> state = new AtomicReference<>(settings);
        when(repo.findById(StorageSettings.SINGLETON_ID)).thenAnswer(inv -> Optional.ofNullable(state.get()));
        when(repo.save(any(StorageSettings.class))).thenAnswer(inv -> {
            StorageSettings saved = inv.getArgument(0);
            state.set(saved);
            return saved;
        });
        return new StorageRuntime(STORAGE, EMPTY_ENV, repo);
    }

    private static StorageRuntime configuredRuntime(String bucket, String accessKey, String secretKey) {
        StorageSettings settings = StorageSettings.singleton();
        settings.updateProvider("s3");
        settings.updateS3("https://acc.r2.cloudflarestorage.com", "auto", bucket, accessKey, secretKey, true);
        return runtime(settings);
    }

    @Test
    void failsLazilyWhenRequiredS3SettingsMissing() {
        S3StorageService service = new S3StorageService(runtime(null), STORAGE);
        assertThatThrownBy(() -> service.signedUrl("images/a.jpg", 600))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WALLORA_S3_");
        S3StorageService blankBucket = new S3StorageService(configuredRuntime("", "ak", "sk"), STORAGE);
        assertThatThrownBy(() -> blankBucket.signedUrl("images/a.jpg", 600))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WALLORA_S3_BUCKET");
    }

    @Test
    void presignsGetAndDownloadUrlsWithPathStyleBucketPrefix() {
        S3StorageService service = new S3StorageService(
                configuredRuntime("wallora", "AKIA123", "secret-key"), STORAGE);

        String view = service.signedUrl("images/local-ai/abc/original.jpg", 600);
        String download = service.downloadUrl("images/local-ai/abc/original.jpg", 600);

        assertThat(service.provider()).isEqualTo("s3");
        assertThat(view)
                .startsWith("https://acc.r2.cloudflarestorage.com/wallora/images/local-ai/abc/original.jpg?")
                .contains("X-Amz-Signature=")
                .contains("X-Amz-Expires=600");
        assertThat(download).startsWith("https://acc.r2.cloudflarestorage.com/wallora/images/")
                .contains("response-content-disposition=")
                .contains("attachment");
    }

    @Test
    void clampsTtlIntoAllowedRange() {
        S3StorageService service = new S3StorageService(
                configuredRuntime("wallora", "AKIA123", "secret-key"), STORAGE);

        String view = service.signedUrl("images/a.jpg", 99_999_999L);

        assertThat(view).contains("X-Amz-Expires=604800");
    }

    @Test
    void rebuildsClientAfterRuntimeConfigChange() {
        StorageSettings settings = StorageSettings.singleton();
        settings.updateProvider("s3");
        settings.updateS3("https://acc.r2.cloudflarestorage.com", "auto", "first", "AKIA123", "secret-key", true);
        StorageRuntime runtime = runtime(settings);
        S3StorageService service = new S3StorageService(runtime, STORAGE);

        String before = service.signedUrl("images/a.jpg", 600);
        assertThat(before).startsWith("https://acc.r2.cloudflarestorage.com/first/");

        runtime.saveS3Config(new StorageRuntime.S3ConfigUpdate(
                "https://acc.r2.cloudflarestorage.com", "auto", "second", null, null, true));
        String after = service.signedUrl("images/a.jpg", 600);
        assertThat(after).startsWith("https://acc.r2.cloudflarestorage.com/second/");
    }
}
