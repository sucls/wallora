package com.cycads.app.wallora.api.system;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.release.domain.AppRelease;
import com.cycads.app.wallora.release.service.AppReleaseService;
import com.cycads.app.wallora.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AppReleaseControllerTest {

    private AppReleaseService releaseService;
    private StorageService storageService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        releaseService = mock(AppReleaseService.class);
        storageService = mock(StorageService.class);
        when(storageService.provider()).thenReturn("local");
        mvc = MockMvcBuilders.standaloneSetup(
                        new AdminReleaseController(releaseService),
                        new PublicAppReleaseController(releaseService, storageService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static AppReleaseService.Manifest manifest() {
        return new AppReleaseService.Manifest("android", "0.1.9", 10,
                "/wallora-update/wallora-android.apk", "/api/v1/app/releases/1/download",
                123456, "a".repeat(64), "修复更新", "2026-12-23T00:00:00Z", true, 8);
    }

    @Test
    void legacyManifestIsFlatJsonWithoutWrapper() throws Exception {
        when(releaseService.currentManifest("android", "default")).thenReturn(java.util.Optional.of(manifest()));

        mvc.perform(get("/wallora-update/latest.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionName").value("0.1.9"))
                .andExpect(jsonPath("$.versionCode").value(10))
                .andExpect(jsonPath("$.apkUrl").value("/wallora-update/wallora-android.apk"))
                .andExpect(jsonPath("$.forceUpdate").value(true))
                .andExpect(jsonPath("$.minVersionCode").value(8))
                .andExpect(jsonPath("$.code").doesNotExist());

        mvc.perform(get("/api/v1/app/releases/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.versionCode").value(10));
    }

    @Test
    void legacyApkServesCurrentPublishedBytes() throws Exception {
        AppRelease release = mock(AppRelease.class);
        when(release.getApkKey()).thenReturn("releases/android/default/10/wallora-android.apk");
        when(release.getVersionName()).thenReturn("0.1.9");
        when(release.getSha256()).thenReturn("a".repeat(64));
        when(releaseService.currentPublished("android", "default")).thenReturn(java.util.Optional.of(release));
        when(storageService.read(anyString())).thenReturn("apk-bytes".getBytes());

        mvc.perform(get("/wallora-update/wallora-android.apk"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/vnd.android.package-archive"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Release-Sha256", "a".repeat(64)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes("apk-bytes".getBytes()));
    }

    @Test
    void adminUploadAndStateChanges() throws Exception {
        byte[] bytes = new byte[8];
        bytes[0] = 'P';
        bytes[1] = 'K';
        bytes[2] = 3;
        bytes[3] = 4;
        AppReleaseService.ReleaseView view = new AppReleaseService.ReleaseView(
                1L, "android", "default", "0.1.9", 10, 8, "a".repeat(64), "",
                false, 0, "PUBLISHED", null, null,
                "/wallora-update/wallora-android.apk", "/api/v1/app/releases/1/download");
        when(releaseService.upload(any())).thenReturn(view);
        when(releaseService.publish(1L)).thenReturn(view);
        when(releaseService.list()).thenReturn(List.of(view));

        mvc.perform(multipart("/api/admin/releases")
                        .file(new MockMultipartFile("file", "app.apk", "application/vnd.android.package-archive", bytes))
                        .param("versionName", "0.1.9")
                        .param("versionCode", "10")
                        .param("notes", "修复")
                        .param("publish", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.versionCode").value(10));

        mvc.perform(post("/api/admin/releases/1/publish")).andExpect(status().isOk());
        mvc.perform(post("/api/admin/releases/1/rollback")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/releases")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].versionName").value("0.1.9"));
        mvc.perform(post("/api/admin/releases/1/unpublish")).andExpect(status().isOk());
        verify(releaseService).unpublish(1L);
    }

    @Test
    void missingPublishedVersionReturns404() throws Exception {
        when(releaseService.currentManifest("android", "default")).thenReturn(java.util.Optional.empty());
        when(releaseService.currentPublished("android", "default")).thenReturn(java.util.Optional.empty());
        when(releaseService.apkForDownload(anyLong()))
                .thenThrow(new BusinessException(ErrorCode.RELEASE_NOT_FOUND, "发布版本 99 不存在"));

        mvc.perform(get("/wallora-update/latest.json")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/app/releases/latest")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(46400));
        mvc.perform(get("/api/v1/app/releases/99/download")).andExpect(status().isNotFound());
    }
}
