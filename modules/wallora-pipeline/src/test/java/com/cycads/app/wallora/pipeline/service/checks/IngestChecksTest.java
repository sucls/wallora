package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.pipeline.service.IngestProperties;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IngestChecksTest {

    private final IngestProperties properties = new IngestProperties(1200, 0.85, 0, 20971520, false, 0, 0, 0);

    private CheckContext context(int w, int h, RightsFlags rights, byte[] bytes) {
        NormalizedItem item = new NormalizedItem("stub", "id-1", "T", null, null,
                w, h, "image", "L", null, rights, null, null, null, null, null);
        return new CheckContext(item, new FetchedAsset(bytes, "image/png", null));
    }

    @Test
    void rightsPresentRejectsNullFlagsOnly() {
        RightsPresentCheck check = new RightsPresentCheck();
        assertThat(check.check(context(1500, 2500, null, new byte[10]), Map.of()))
                .contains("缺少权利位");
        assertThat(check.check(context(1500, 2500, RightsFlags.publicDomain(), new byte[10]), Map.of()))
                .isNull();
        assertThat(check.definition().mandatory()).isTrue();
    }

    @Test
    void dimensionsValidRejectsNonPositive() {
        DimensionsValidCheck check = new DimensionsValidCheck();
        assertThat(check.check(context(0, 100, RightsFlags.publicDomain(), new byte[10]), Map.of()))
                .contains("尺寸非法");
        assertThat(check.check(context(1500, 2500, RightsFlags.publicDomain(), new byte[10]), Map.of()))
                .isNull();
        assertThat(check.definition().mandatory()).isTrue();
    }

    @Test
    void minLongSideUsesConfiguredThreshold() {
        MinLongSideCheck check = new MinLongSideCheck(properties);
        Map<String, Object> params = Map.of("min-long-side", 960);
        assertThat(check.check(context(800, 950, RightsFlags.publicDomain(), new byte[10]), params))
                .contains("分辨率不足");
        assertThat(check.check(context(1000, 961, RightsFlags.publicDomain(), new byte[10]), params))
                .isNull();
    }

    @Test
    void minAspectRatioRejectsLandscape() {
        MinAspectRatioCheck check = new MinAspectRatioCheck(properties);
        assertThat(check.check(context(3000, 1000, RightsFlags.publicDomain(), new byte[10]), Map.of()))
                .contains("比例不符");
        assertThat(check.check(context(1200, 1500, RightsFlags.publicDomain(), new byte[10]), Map.of()))
                .isNull();
    }

    @Test
    void fileSizeRejectsOutOfRange() {
        FileSizeCheck check = new FileSizeCheck(properties);
        assertThat(check.check(context(1500, 2500, RightsFlags.publicDomain(), new byte[5]),
                Map.of("min-bytes", 10, "max-bytes", 100))).contains("文件过小");
        assertThat(check.check(context(1500, 2500, RightsFlags.publicDomain(), new byte[200]),
                Map.of("min-bytes", 10, "max-bytes", 100))).contains("文件过大");
        assertThat(check.check(context(1500, 2500, RightsFlags.publicDomain(), new byte[50]),
                Map.of("min-bytes", 10, "max-bytes", 100))).isNull();
    }

    @Test
    void registryReturnsFirstRejectionAndSkipsDisabled() {
        IngestCheckRegistry registry = new IngestCheckRegistry(List.of(
                new RightsPresentCheck(),
                new DimensionsValidCheck(),
                new MinLongSideCheck(properties),
                new MinAspectRatioCheck(properties),
                new FileSizeCheck(properties)));

        // 全部启用：尺寸非法先触发（注册序第二个），即使长边也不达标
        Map<String, IngestCheckRegistry.EffectiveCheck> allOn = Map.of(
                "rights-present", on(Map.of()),
                "dimensions-valid", on(Map.of()),
                "min-long-side", on(Map.of()),
                "min-aspect-ratio", on(Map.of()),
                "file-size", on(Map.of()));
        assertThat(registry.evaluate(context(0, 100, RightsFlags.publicDomain(), new byte[10]), allOn))
                .contains("尺寸非法");

        // 停掉 dimensions-valid：轮到 min-long-side
        Map<String, IngestCheckRegistry.EffectiveCheck> dimsOff = Map.of(
                "rights-present", on(Map.of()),
                "dimensions-valid", off(Map.of()),
                "min-long-side", on(Map.of()),
                "min-aspect-ratio", on(Map.of()),
                "file-size", on(Map.of()));
        assertThat(registry.evaluate(context(600, 800, RightsFlags.publicDomain(), new byte[10]), dimsOff))
                .contains("分辨率不足");

        // 全部停用：通过
        Map<String, IngestCheckRegistry.EffectiveCheck> allOff = Map.of(
                "rights-present", off(Map.of()),
                "dimensions-valid", off(Map.of()),
                "min-long-side", off(Map.of()),
                "min-aspect-ratio", off(Map.of()),
                "file-size", off(Map.of()));
        assertThat(registry.evaluate(context(600, 800, null, new byte[0]), allOff)).isNull();

        assertThatThrownBy(() -> registry.require("nope"))
                .isInstanceOf(BusinessException.class);
    }

    private static IngestCheckRegistry.EffectiveCheck on(Map<String, Object> params) {
        return new IngestCheckRegistry.EffectiveCheck(true, params);
    }

    private static IngestCheckRegistry.EffectiveCheck off(Map<String, Object> params) {
        return new IngestCheckRegistry.EffectiveCheck(false, params);
    }
}
