package com.cycads.app.wallora.release.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.release.domain.AppRelease;
import com.cycads.app.wallora.release.query.AppReleaseRepository;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AppReleaseServiceTest {

    private AppReleaseRepository repository;
    private StorageService storageService;
    private AppReleaseService service;
    private final Map<Long, AppRelease> rows = new LinkedHashMap<>();
    private long nextId = 1;

    @BeforeEach
    void setUp() {
        rows.clear();
        nextId = 1;
        repository = mock(AppReleaseRepository.class);
        storageService = mock(StorageService.class);
        when(storageService.provider()).thenReturn("local");
        doAnswer(inv -> {
            rows.remove(((AppRelease) inv.getArgument(0)).getId());
            return null;
        }).when(repository).delete(any(AppRelease.class));
        when(repository.save(any(AppRelease.class))).thenAnswer(inv -> {
            AppRelease release = inv.getArgument(0);
            if (release.getId() == null) {
                // 通过反射写入自增 ID，仅测试内存仓库需要
                try {
                    var field = AppRelease.class.getDeclaredField("id");
                    field.setAccessible(true);
                    field.set(release, nextId++);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }
            rows.put(release.getId(), release);
            return release;
        });
        when(repository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(rows.get(inv.getArgument(0))));
        when(repository.findAllByOrderByVersionCodeDesc()).thenAnswer(inv ->
                rows.values().stream().sorted(Comparator.comparingLong(AppRelease::getVersionCode).reversed()).toList());
        when(repository.findByPlatformAndChannelOrderByVersionCodeDesc(anyString(), anyString())).thenAnswer(inv ->
                rows.values().stream()
                        .filter(r -> r.getPlatform().equals(inv.getArgument(0)) && r.getChannel().equals(inv.getArgument(1)))
                        .sorted(Comparator.comparingLong(AppRelease::getVersionCode).reversed()).toList());
        when(repository.findFirstByPlatformAndChannelAndStatusOrderByVersionCodeDesc(anyString(), anyString(), anyString()))
                .thenAnswer(inv -> rows.values().stream()
                        .filter(r -> r.getPlatform().equals(inv.getArgument(0))
                                && r.getChannel().equals(inv.getArgument(1))
                                && r.getStatus().equals(inv.getArgument(2)))
                        .max(Comparator.comparingLong(AppRelease::getVersionCode)));
        when(repository.findByPlatformAndChannelAndVersionCode(anyString(), anyString(), anyLong()))
                .thenAnswer(inv -> rows.values().stream()
                        .filter(r -> r.getPlatform().equals(inv.getArgument(0))
                                && r.getChannel().equals(inv.getArgument(1))
                                && r.getVersionCode() == (long) inv.getArgument(2))
                        .findFirst());
        when(repository.findMaxVersionCode(anyString(), anyString())).thenAnswer(inv ->
                rows.values().stream()
                        .filter(r -> r.getPlatform().equals(inv.getArgument(0)) && r.getChannel().equals(inv.getArgument(1)))
                        .mapToLong(AppRelease::getVersionCode).max().stream().boxed().findFirst());
        doAnswer(inv -> {
            String platform = inv.getArgument(0);
            String channel = inv.getArgument(1);
            Long keepId = inv.getArgument(2);
            rows.values().stream()
                    .filter(r -> r.getPlatform().equals(platform) && r.getChannel().equals(channel)
                            && r.isPublished() && !r.getId().equals(keepId))
                    .forEach(AppRelease::markArchived);
            return 1;
        }).when(repository).archiveOthers(anyString(), anyString(), anyLong());
        service = new AppReleaseService(repository, storageService,
                new AppReleaseProperties(536_870_912L, 20, "default"));
    }

    private static byte[] apkBytes(String marker) {
        byte[] bytes = new byte[32];
        bytes[0] = 'P';
        bytes[1] = 'K';
        bytes[2] = 3;
        bytes[3] = 4;
        System.arraycopy(marker.getBytes(), 0, bytes, 4, marker.length());
        return bytes;
    }

    private AppReleaseService.ReleaseView upload(String versionName, long code, boolean publish) {
        return service.upload(new AppReleaseService.UploadCommand(
                "android", "default", versionName, code, "更新说明 " + code, false, 0, publish, apkBytes("v" + code)));
    }

    @Test
    void uploadPublishesAndServesLegacyManifestAndApk() {
        AppReleaseService.ReleaseView view = upload("0.1.9", 10, true);

        assertThat(view.status()).isEqualTo(AppRelease.STATUS_PUBLISHED);
        assertThat(view.sha256()).hasSize(64);
        assertThat(view.apkUrl()).isEqualTo("/wallora-update/wallora-android.apk");
        assertThat(view.downloadUrl()).isEqualTo("/api/v1/app/releases/" + view.id() + "/download");
        verify(storageService).put(anyString(), any(byte[].class), anyString());

        var manifest = service.currentManifest("android", "default").orElseThrow();
        assertThat(manifest.versionName()).isEqualTo("0.1.9");
        assertThat(manifest.versionCode()).isEqualTo(10);
        assertThat(manifest.notes()).isEqualTo("更新说明 10");
        assertThat(manifest.apkUrl()).isEqualTo("/wallora-update/wallora-android.apk");
    }

    @Test
    void uploadArchivesBeforeInsertToAvoidPartialUniqueConflict() {
        // save 模拟 IDENTITY 立即 INSERT：若此时仍有另一条 PUBLISHED，则违反部分唯一索引
        doAnswer(inv -> {
            AppRelease candidate = inv.getArgument(0);
            if (candidate.isPublished() && rows.values().stream()
                    .anyMatch(r -> r.isPublished() && !Objects.equals(r.getId(), candidate.getId()))) {
                throw new IllegalStateException("duplicate key violates unique constraint uq_app_releases_published");
            }
            if (candidate.getId() == null) {
                var field = AppRelease.class.getDeclaredField("id");
                field.setAccessible(true);
                field.set(candidate, nextId++);
            }
            rows.put(candidate.getId(), candidate);
            return candidate;
        }).when(repository).save(any(AppRelease.class));

        upload("0.1.8", 9, true);
        AppReleaseService.ReleaseView second = upload("0.1.9", 10, true);
        assertThat(second.status()).isEqualTo(AppRelease.STATUS_PUBLISHED);
        assertThat(service.currentManifest("android", "default").orElseThrow().versionCode()).isEqualTo(10);
    }

    @Test
    void publishAndRollbackKeepSinglePublishedVersion() {
        AppReleaseService.ReleaseView first = upload("0.1.8", 9, true);
        AppReleaseService.ReleaseView second = upload("0.1.9", 10, true);

        assertThat(service.currentManifest("android", "default").orElseThrow().versionCode()).isEqualTo(10);
        assertThat(rows.get(first.id()).isPublished()).isFalse();
        assertThat(rows.get(second.id()).isPublished()).isTrue();

        service.publish(first.id());
        assertThat(service.currentManifest("android", "default").orElseThrow().versionCode()).isEqualTo(9);
        assertThat(rows.get(second.id()).isPublished()).isFalse();

        assertThatThrownBy(() -> service.unpublish(second.id()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RELEASE_CONFLICT);
        service.unpublish(first.id());
        assertThat(service.currentManifest("android", "default")).isEmpty();
    }

    @Test
    void rejectsNonApkAndVersionDowngrade() {
        assertThatThrownBy(() -> service.upload(new AppReleaseService.UploadCommand(
                "android", "default", "0.1.9", 10, "", false, 0, true, "not an apk".getBytes())))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RELEASE_BAD_REQUEST);

        upload("0.1.9", 10, false);
        assertThatThrownBy(() -> upload("0.1.8", 9, true))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RELEASE_CONFLICT);
        assertThatThrownBy(() -> upload("0.1.9", 10, true))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RELEASE_CONFLICT);
    }

    @Test
    void archiveUploadDoesNotBecomeCurrent() {
        upload("0.1.9", 10, false);
        assertThat(service.currentManifest("android", "default")).isEmpty();
        assertThat(service.list()).hasSize(1);
    }

    @Test
    void pruneHistoryKeepsNewestPublishedVersion() {
        AppReleaseProperties small = new AppReleaseProperties(536_870_912L, 2, "default");
        service = new AppReleaseService(repository, storageService, small);
        upload("0.1.7", 8, true);
        upload("0.1.8", 9, true);
        upload("0.1.9", 10, true);

        assertThat(service.list()).extracting(AppReleaseService.ReleaseView::versionCode)
                .containsExactlyInAnyOrder(9L, 10L);
        assertThat(service.currentManifest("android", "default").orElseThrow().versionCode()).isEqualTo(10);
        verify(storageService).delete("releases/android/default/8/wallora-android.apk");
    }
}
