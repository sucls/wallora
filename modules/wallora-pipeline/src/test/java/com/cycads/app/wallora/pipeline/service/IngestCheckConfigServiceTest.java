package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.pipeline.query.IngestCheckConfigRepository;
import com.cycads.app.wallora.pipeline.service.checks.DimensionsValidCheck;
import com.cycads.app.wallora.pipeline.service.checks.FileSizeCheck;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheckRegistry;
import com.cycads.app.wallora.pipeline.service.checks.MinAspectRatioCheck;
import com.cycads.app.wallora.pipeline.service.checks.MinLongSideCheck;
import com.cycads.app.wallora.pipeline.service.checks.RightsPresentCheck;
import com.cycads.app.wallora.pipeline.domain.IngestCheckConfigEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IngestCheckConfigServiceTest {

    private IngestCheckConfigRepository repository;
    private IngestCheckConfigService service;

    @BeforeEach
    void setUp() {
        IngestProperties properties = new IngestProperties(1200, 0.85, 0, 20971520, false, 0, 0, 0);
        IngestCheckRegistry registry = new IngestCheckRegistry(List.of(
                new RightsPresentCheck(),
                new DimensionsValidCheck(),
                new MinLongSideCheck(properties),
                new MinAspectRatioCheck(properties),
                new FileSizeCheck(properties)));
        repository = mock(IngestCheckConfigRepository.class);
        // save 原样返回入参（update 走「无既有行则新建」路径，saved 不能为空）
        when(repository.save(any(IngestCheckConfigEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        service = new IngestCheckConfigService(repository, registry);
    }

    @Test
    void emptyDbResolvesToComponentDefaults() {
        when(repository.findAll()).thenReturn(List.of());

        Map<String, IngestCheckRegistry.EffectiveCheck> effective = service.effectiveConfigs();

        assertThat(effective.get("min-long-side").params())
                .containsEntry("min-long-side", 1200);
        assertThat(effective.get("min-long-side").enabled()).isTrue();
        assertThat(effective.get("rights-present").enabled()).isTrue();
    }

    @Test
    void dbRowOverridesDefaults() {
        IngestCheckConfigEntity row = IngestCheckConfigEntity.of(
                "min-long-side", true, Map.of("min-long-side", 960));
        when(repository.findAll()).thenReturn(List.of(row));

        Map<String, IngestCheckRegistry.EffectiveCheck> effective = service.effectiveConfigs();

        assertThat(effective.get("min-long-side").params())
                .containsEntry("min-long-side", 960);
    }

    @Test
    void listExposesMetadataDefaultsAndEffectiveValues() {
        when(repository.findAll()).thenReturn(List.of());

        List<IngestCheckConfigService.CheckView> views = service.list();

        assertThat(views).hasSize(5);
        IngestCheckConfigService.CheckView longSide = views.stream()
                .filter(v -> v.key().equals("min-long-side")).findFirst().orElseThrow();
        assertThat(longSide.name()).isEqualTo("最小长边");
        assertThat(longSide.mandatory()).isFalse();
        assertThat(longSide.defaults()).containsEntry("min-long-side", 1200);
        assertThat(longSide.enabled()).isTrue();
        IngestCheckConfigService.CheckView rights = views.stream()
                .filter(v -> v.key().equals("rights-present")).findFirst().orElseThrow();
        assertThat(rights.mandatory()).isTrue();
    }

    @Test
    void updateUnknownKeyIsRejected() {
        assertThatThrownBy(() -> service.update("nope", true, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未知校验组件");
    }

    @Test
    void disablingMandatoryCheckIsRejected() {
        assertThatThrownBy(() -> service.update("rights-present", false, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可停用");
    }

    @Test
    void paramsAreReplacedAsFullSetWithValidation() {
        assertThatThrownBy(() -> service.update("min-long-side", null,
                Map.of("wrong-key", 1))).hasMessageContaining("未知参数");
        assertThatThrownBy(() -> service.update("min-long-side", null,
                Map.of())).hasMessageContaining("缺少参数");
        assertThatThrownBy(() -> service.update("min-long-side", null,
                Map.of("min-long-side", 0))).hasMessageContaining("不能小于");
        assertThatThrownBy(() -> service.update("min-long-side", null,
                Map.of("min-long-side", "abc"))).hasMessageContaining("必须是数字");
    }

    @Test
    void enabledOnlyUpdateKeepsParamsUnvalidated() {
        // 只改开关不传 params：不触发参数校验，落库 enabled
        IngestCheckConfigService.CheckView view = service.update("file-size", false, null);

        assertThat(view.enabled()).isFalse();
        assertThat(view.params()).containsEntry("max-bytes", 20971520L);
    }

    @Test
    void fullParamsUpdatePersistsAndReturnsEffective() {
        IngestCheckConfigService.CheckView view = service.update("file-size", true,
                Map.of("min-bytes", 100, "max-bytes", 1048576));

        assertThat(view.params())
                .containsEntry("min-bytes", 100L)
                .containsEntry("max-bytes", 1048576L);
    }
}
