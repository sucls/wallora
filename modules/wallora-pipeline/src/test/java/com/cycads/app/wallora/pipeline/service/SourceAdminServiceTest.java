package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.ingest.config.AdapterConfigParser;
import com.cycads.app.wallora.ingest.spi.IngestAdapterRegistry;
import com.cycads.app.wallora.ingest.adapter.api.ApiAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.api.DeclarativeApiAdapter;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryAdapter;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.site.SiteAdapterFactory;
import com.cycads.app.wallora.pipeline.domain.SourceEntity;
import com.cycads.app.wallora.pipeline.query.SourceRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SourceAdminServiceTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String API_CONFIG = """
            {
              "base-url": "https://api.example.test",
              "path": "/search",
              "params": {"q": "{query}", "limit": "{maxResults}"},
              "items-path": "data",
              "fields": {"external-id": "id", "image-url": ["url"]},
              "license": "CC0 1.0",
              "redistributable": true
            }
            """;

    private SourceRepository sourceRepository;
    private IngestAdapterRegistry registry;
    private SourceAdminService service;

    @BeforeEach
    void setUp() {
        sourceRepository = mock(SourceRepository.class);
        registry = mock(IngestAdapterRegistry.class);
        service = new SourceAdminService(sourceRepository, new AdapterConfigParser(),
                new SiteAdapterFactory(), new ApiAdapterFactory(), new DirectoryAdapterFactory(), registry);
        when(sourceRepository.save(any(SourceEntity.class))).thenAnswer(inv -> {
            SourceEntity saved = inv.getArgument(0);
            if (saved.getId() == null) {
                ReflectionTestUtils.setField(saved, "id", 11L);
            }
            return saved;
        });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(String json) {
        try {
            return new HashMap<>(JSON.readValue(json, Map.class));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void createFillsNameValidatesSavesAndReloadsRegistry() {
        when(sourceRepository.existsByName("db-api")).thenReturn(false);

        SourceAdminService.SourceView view = service.create(new SourceAdminService.CreateSource(
                "db-api", "api", map(API_CONFIG), null));

        assertThat(view.id()).isEqualTo(11L);
        assertThat(view.name()).isEqualTo("db-api");
        assertThat(view.adapterType()).isEqualTo("api");
        assertThat(view.adapterBean()).isEqualTo(DeclarativeApiAdapter.class.getName());
        assertThat(view.enabled()).isTrue();
        assertThat(view.configured()).isTrue();
        assertThat(view.config()).containsEntry("name", "db-api");
        verify(registry).reload();
    }

    @Test
    void createRejectsInvalidConfigWithoutSavingOrReloading() {
        when(sourceRepository.existsByName("broken-api")).thenReturn(false);
        Map<String, Object> config = map(API_CONFIG);
        config.remove("license");

        assertThatThrownBy(() -> service.create(
                new SourceAdminService.CreateSource("broken-api", "api", config, true)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("license");
        verify(sourceRepository, never()).save(any());
        verify(registry, never()).reload();
    }

    @Test
    void createRejectsDuplicateName() {
        when(sourceRepository.existsByName("cleveland")).thenReturn(true);

        assertThatThrownBy(() -> service.create(
                new SourceAdminService.CreateSource("cleveland", "api", map(API_CONFIG), true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已存在");
        verify(sourceRepository, never()).save(any());
    }

    @Test
    void createRejectsConfigNameMismatch() {
        Map<String, Object> config = map(API_CONFIG);
        config.put("name", "another-name");

        assertThatThrownBy(() -> service.create(
                new SourceAdminService.CreateSource("db-api", "api", config, true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("config.name");
        verify(sourceRepository, never()).save(any());
    }

    @Test
    void createAcceptsDirectorySourceWhenPathExists(@TempDir Path dir) {
        when(sourceRepository.existsByName("local-dir")).thenReturn(false);
        Map<String, Object> config = new HashMap<>();
        config.put("path", dir.toString());

        SourceAdminService.SourceView view = service.create(
                new SourceAdminService.CreateSource("local-dir", "directory", config, null));

        assertThat(view.adapterType()).isEqualTo("directory");
        assertThat(view.adapterBean()).isEqualTo(DirectoryAdapter.class.getName());
        assertThat(view.config()).containsEntry("name", "local-dir").containsEntry("path", dir.toString());
        verify(registry).reload();
    }

    @Test
    void createRejectsDirectorySourceWithMissingPath() {
        when(sourceRepository.existsByName("missing-dir")).thenReturn(false);
        Map<String, Object> config = new HashMap<>();
        config.put("path", tempMissingPath());

        assertThatThrownBy(() -> service.create(
                new SourceAdminService.CreateSource("missing-dir", "directory", config, true)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("目录不存在");
        verify(sourceRepository, never()).save(any());
    }

    private static String tempMissingPath() {
        return Path.of(System.getProperty("java.io.tmpdir"), "wallora-missing-" + System.nanoTime()).toString();
    }

    @Test
    void createRejectsNonDeclarativeType() {
        assertThatThrownBy(() -> service.create(
                new SourceAdminService.CreateSource("db-upload", "upload", map(API_CONFIG), true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("adapterType");
    }

    @Test
    void updateToggleEnabledKeepsExistingAdapterBeanAndConfig() {
        String bean = "com.cycads.app.wallora.ingest.adapter.api.builtin.ClevelandAdapter";
        SourceEntity existing = SourceEntity.declared("cleveland", "api", bean, true, Map.of());
        when(sourceRepository.findById(7L)).thenReturn(Optional.of(existing));

        SourceAdminService.SourceView view = service.update(7L,
                new SourceAdminService.UpdateSource(null, null, false));

        assertThat(view.enabled()).isFalse();
        assertThat(view.adapterBean()).isEqualTo(bean);
        assertThat(view.configured()).isFalse();
        verify(registry).reload();
    }

    @Test
    void updateWithConfigSwitchesSourceToDatabaseDefinition() {
        SourceEntity existing = SourceEntity.declared("cleveland", "api",
                "com.cycads.app.wallora.ingest.adapter.api.builtin.ClevelandAdapter", true, Map.of());
        when(sourceRepository.findById(7L)).thenReturn(Optional.of(existing));

        SourceAdminService.SourceView view = service.update(7L,
                new SourceAdminService.UpdateSource(null, map(API_CONFIG), null));

        assertThat(view.configured()).isTrue();
        assertThat(view.adapterBean()).isEqualTo(DeclarativeApiAdapter.class.getName());
        assertThat(view.config()).containsEntry("name", "cleveland");
        assertThat(view.enabled()).isTrue();
        verify(registry).reload();
    }

    @Test
    void enablingPlaceholderWithoutRegisteredAdapterIsRejected() {
        SourceEntity placeholder = SourceEntity.declared("x-twitter", "api", "pending.XTwitterAdapter（待接入）",
                false, Map.of());
        when(sourceRepository.findById(9L)).thenReturn(Optional.of(placeholder));
        when(registry.find("x-twitter")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(9L, new SourceAdminService.UpdateSource(null, null, true)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("尚未注册适配器");
        verify(sourceRepository, never()).save(any());
        verify(registry, never()).reload();
    }

    @Test
    void enablingConfiguredSourceValidatesConfigAndEnv() {
        Map<String, Object> config = map(API_CONFIG);
        config.put("name", "facebook");
        config.put("headers", Map.of("X-Key", "${WALLORA_TEST_UNSET_ENV_7a}"));
        SourceEntity existing = SourceEntity.declared("facebook", "api",
                DeclarativeApiAdapter.class.getName(), false, config);
        when(sourceRepository.findById(12L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.update(12L, new SourceAdminService.UpdateSource(null, null, true)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("WALLORA_TEST_UNSET_ENV_7a");
        verify(sourceRepository, never()).save(any());
    }

    @Test
    void enablingRegisteredBeanSourceWithEmptyConfigSucceeds() {
        SourceEntity existing = SourceEntity.declared("cleveland", "api",
                "com.cycads.app.wallora.ingest.adapter.api.builtin.ClevelandAdapter", false, Map.of());
        when(sourceRepository.findById(7L)).thenReturn(Optional.of(existing));
        when(registry.find("cleveland")).thenReturn(Optional.of(mock(com.cycads.app.wallora.ingest.spi.IngestAdapter.class)));

        SourceAdminService.SourceView view = service.update(7L,
                new SourceAdminService.UpdateSource(null, null, true));

        assertThat(view.enabled()).isTrue();
        verify(registry).reload();
    }

    @Test
    void homepageIsValidatedSavedAndCanBeCleared() {
        when(sourceRepository.existsByName("home-src")).thenReturn(false);
        SourceAdminService.SourceView created = service.create(new SourceAdminService.CreateSource(
                "home-src", "api", map(API_CONFIG), true, " https://example.org/ "));
        assertThat(created.homepageUrl()).isEqualTo("https://example.org/");

        assertThatThrownBy(() -> service.create(new SourceAdminService.CreateSource(
                "bad-home", "api", map(API_CONFIG), true, "ftp://example.org")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.BAD_REQUEST))
                .hasMessageContaining("官网地址");

        SourceEntity existing = SourceEntity.declared("home-src", "api",
                DeclarativeApiAdapter.class.getName(), true, Map.of());
        when(sourceRepository.findById(30L)).thenReturn(Optional.of(existing));
        SourceAdminService.SourceView updated = service.update(30L,
                new SourceAdminService.UpdateSource(null, null, null, "https://example.org/docs"));
        assertThat(updated.homepageUrl()).isEqualTo("https://example.org/docs");

        SourceAdminService.SourceView cleared = service.update(30L,
                new SourceAdminService.UpdateSource(null, null, null, ""));
        assertThat(cleared.homepageUrl()).isNull();
    }

    @Test
    void updateUnknownIdReturnsNotFound() {
        when(sourceRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(99L, new SourceAdminService.UpdateSource(null, null, true)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}
