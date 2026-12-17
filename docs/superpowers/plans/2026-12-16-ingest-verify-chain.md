# 入库校验组件链 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把 `IngestPipeline#verify` 拆成可独立启停、可配参数的检查组件链；配置存库（`ingest_check_configs`），库内缺行回退 yml/properties 默认值；管理端新增「校验组件」页（视觉按参考截图）；顺带优化采集任务页布局。

**Architecture:** 校验链放 `modules/wallora-pipeline` 的 `service/checks` 包：每个组件一个 `IngestCheck` 实现（含元数据定义），`IngestCheckRegistry` 按序执行启用的组件并返回第一个拒绝原因。`IngestCheckConfigService` 负责「库内配置 > 组件默认值」的解析与带校验的写入。管道每批次开始时解析一次配置。默认值声明在 `IngestProperties`（yml 可覆盖）。

**Tech Stack:** Java 17 / Spring Boot / JPA + Flyway(PostgreSQL jsonb) / JUnit5 + Mockito + AssertJ；React 19 + antd v6 + react-query；openapi-typescript。

**Spec:** `docs/superpowers/specs/2026-12-16-ingest-verify-chain-design.md`

**约定（重要）：** 按用户全局 git 纪律，本计划**不包含任何 git commit 步骤**。每个 Task 的验证步骤通过后即视为该 Task 完成，由用户在会话中明确要求时才提交。

**后端测试命令：** `mvn -q -pl modules/wallora-pipeline -am test`（管道模块）、`mvn -q -pl apps/server -am test`（服务器模块，含 ArchUnit）。
**前端验证命令：** `cd apps/admin-web && npm run build`（tsc --noEmit + vite build）。

---

### Task 1: checks 核心包（接口、5 个组件、注册表、Properties 扩展）

**Files:**
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/CheckContext.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/IngestCheck.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/Params.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/RightsPresentCheck.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/DimensionsValidCheck.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/MinLongSideCheck.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/MinAspectRatioCheck.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/FileSizeCheck.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/checks/IngestCheckRegistry.java`
- Modify: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/IngestProperties.java`
- Modify: `modules/wallora-pipeline/src/test/java/com/cycads/app/wallora/pipeline/service/IngestPipelineTest.java:108`（构造参数 4 个→适配新签名，本 Task 只做最小改动让它编译，行为断言在 Task 3 统一核对）
- Test: `modules/wallora-pipeline/src/test/java/com/cycads/app/wallora/pipeline/service/checks/IngestChecksTest.java`

- [ ] **Step 1: 扩展 IngestProperties（默认值来源，含 yml 兜底）**

`IngestProperties.java` 全文替换为：

```java
package com.cycads.app.wallora.pipeline.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 入库校验组件的默认值（方案 3.3 第 9–10 条）。三层兜底：库内 ingest_check_configs 配置 >
 * 此 properties（yml 可覆盖 wallora.ingest.*）> 代码内联缺省值。
 *
 * @param minLongSide   最小长边像素；做 1080p 派生至少要 1200
 * @param minAspectRatio 高宽比下限（h/w）；低于此值视为横图，裁成手机竖版损失过大
 * @param minFileBytes  文件字节下限；0 表示不限制
 * @param maxFileBytes  文件字节上限；防止超大原图撑爆存储
 */
@ConfigurationProperties(prefix = "wallora.ingest")
public record IngestProperties(
        int minLongSide,
        double minAspectRatio,
        long minFileBytes,
        long maxFileBytes
) {
    public IngestProperties {
        minLongSide = minLongSide <= 0 ? 1200 : minLongSide;
        minAspectRatio = minAspectRatio <= 0 ? 0.85 : minAspectRatio;
        minFileBytes = minFileBytes < 0 ? 0 : minFileBytes;
        maxFileBytes = maxFileBytes <= 0 ? 20971520 : maxFileBytes;
    }
}
```

同步修正 `IngestPipelineTest.java:108`：`new IngestProperties(1200, 0.85)` → `new IngestProperties(1200, 0.85, 0, 20971520)`。

- [ ] **Step 2: 写失败测试 `IngestChecksTest`**

创建 `modules/wallora-pipeline/src/test/java/com/cycads/app/wallora/pipeline/service/checks/IngestChecksTest.java`：

```java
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

    private final IngestProperties properties = new IngestProperties(1200, 0.85, 0, 20971520);

    private CheckContext context(int w, int h, RightsFlags rights, byte[] bytes) {
        NormalizedItem item = new NormalizedItem("stub", "id-1", "T", null, null,
                w, h, "image", "L", null, rights, null, null, null);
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
        assertThat(check.check(context(800, 960, RightsFlags.publicDomain(), new byte[10]), params))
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
```

- [ ] **Step 3: 运行测试确认失败**

Run: `mvn -q -pl modules/wallora-pipeline test -Dtest=IngestChecksTest`
Expected: 编译失败（checks 包不存在）。

- [ ] **Step 4: 实现 checks 包 9 个文件**

`CheckContext.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;

/** 校验上下文：规范化条目 + 取回的原图（文件大小校验需要字节）。 */
public record CheckContext(NormalizedItem item, FetchedAsset asset) {
}
```

`IngestCheck.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import java.util.List;
import java.util.Map;

/**
 * 入库校验组件：一段可独立启停、可配参数的校验。
 * check 返回 null 表示通过，否则为拒绝原因（写入 ingest_items.last_error）。
 */
public interface IngestCheck {

    CheckDefinition definition();

    String check(CheckContext context, Map<String, Object> params);

    /** 组件元数据：管理端列表与参数表单的来源。 */
    record CheckDefinition(
            String key,
            String name,
            String description,
            boolean mandatory,
            boolean enabledByDefault,
            List<ParamDef> params
    ) {
    }

    /** 参数定义；min/max 为 null 表示不限。defaultValue 绑定 IngestProperties。 */
    record ParamDef(String name, String type, Number defaultValue, Number min, Number max) {
    }
}
```

`Params.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import java.util.Map;

/** jsonb 参数（Number 或其子类）的安全读取。 */
public final class Params {

    private Params() {
    }

    public static int toInt(Map<String, Object> params, String key, int fallback) {
        Object value = params.get(key);
        return value instanceof Number n ? n.intValue() : fallback;
    }

    public static long toLong(Map<String, Object> params, String key, long fallback) {
        Object value = params.get(key);
        return value instanceof Number n ? n.longValue() : fallback;
    }

    public static double toDouble(Map<String, Object> params, String key, double fallback) {
        Object value = params.get(key);
        return value instanceof Number n ? n.doubleValue() : fallback;
    }
}
```

`RightsPresentCheck.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 权利位检查：缺权利位无法判断能否分发。入库前置条件（Image.create 强制 rightsFlags 非空），不可停用。 */
@Component
@Order(1)
public class RightsPresentCheck implements IngestCheck {

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("rights-present", "权利位检查",
                "缺少权利位时无法判断能否分发，拒绝入库", true, true, List.of());
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        return context.item().rightsFlags() == null ? "缺少权利位：无法判断能否分发" : null;
    }
}
```

`DimensionsValidCheck.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 尺寸合法性：宽高必须为正。入库前置条件（Image.create 强制宽高为正），不可停用。 */
@Component
@Order(2)
public class DimensionsValidCheck implements IngestCheck {

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("dimensions-valid", "尺寸合法性",
                "宽高必须为正数，否则无法落库与派生", true, true, List.of());
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        int w = context.item().width();
        int h = context.item().height();
        return w <= 0 || h <= 0 ? "尺寸非法: " + w + "x" + h : null;
    }
}
```

`MinLongSideCheck.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.pipeline.service.IngestProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 最小长边：长边低于阈值拒绝入库；默认值取 wallora.ingest.min-long-side。 */
@Component
@Order(3)
@RequiredArgsConstructor
public class MinLongSideCheck implements IngestCheck {

    private final IngestProperties properties;

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("min-long-side", "最小长边",
                "长边低于阈值拒绝入库；做 1080p 派生建议 ≥ 1200",
                false, true,
                List.of(new ParamDef("min-long-side", "int", properties.minLongSide(), 1, null)));
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        int min = Params.toInt(params, "min-long-side", properties.minLongSide());
        int longSide = context.item().longSide();
        return longSide < min ? "分辨率不足: 长边 " + longSide + " < " + min : null;
    }
}
```

`MinAspectRatioCheck.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.pipeline.service.IngestProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 最小高宽比：h/w 低于阈值拒绝；默认值取 wallora.ingest.min-aspect-ratio。 */
@Component
@Order(4)
@RequiredArgsConstructor
public class MinAspectRatioCheck implements IngestCheck {

    private final IngestProperties properties;

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("min-aspect-ratio", "最小高宽比",
                "h/w 低于阈值拒绝；手机竖版画布（9:19.5）建议 ≥ 0.85",
                false, true,
                List.of(new ParamDef("min-aspect-ratio", "double", properties.minAspectRatio(), 0.0001, null)));
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        double min = Params.toDouble(params, "min-aspect-ratio", properties.minAspectRatio());
        double ratio = context.item().aspectRatio();
        return ratio < min ? String.format("比例不符: h/w=%.2f < %.2f", ratio, min) : null;
    }
}
```

`FileSizeCheck.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.pipeline.service.IngestProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 文件大小：字节数超出 [最小, 最大] 拒绝；默认值取 wallora.ingest.min/max-file-bytes。 */
@Component
@Order(5)
@RequiredArgsConstructor
public class FileSizeCheck implements IngestCheck {

    private final IngestProperties properties;

    @Override
    public CheckDefinition definition() {
        return new CheckDefinition("file-size", "文件大小",
                "字节数超出 [最小, 最大] 拒绝；防无效小图与超大原图撑爆存储",
                false, true,
                List.of(
                        new ParamDef("min-bytes", "long", properties.minFileBytes(), 0, null),
                        new ParamDef("max-bytes", "long", properties.maxFileBytes(), 1, null)));
    }

    @Override
    public String check(CheckContext context, Map<String, Object> params) {
        long min = Params.toLong(params, "min-bytes", properties.minFileBytes());
        long max = Params.toLong(params, "max-bytes", properties.maxFileBytes());
        long size = context.asset().bytes() == null ? 0 : context.asset().bytes().length;
        if (size < min) {
            return "文件过小: " + size + " 字节 < " + min + " 字节";
        }
        if (size > max) {
            return "文件过大: " + size + " 字节 > " + max + " 字节";
        }
        return null;
    }
}
```

`IngestCheckRegistry.java`：

```java
package com.cycads.app.wallora.pipeline.service.checks;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 校验组件注册表：持有全部组件，按 @Order 顺序对启用的组件逐个执行，返回第一个拒绝原因。 */
@Component
public class IngestCheckRegistry {

    /** 管道运行时视角：组件是否启用 + 生效参数。 */
    public record EffectiveCheck(boolean enabled, Map<String, Object> params) {
    }

    private final List<IngestCheck> checks;
    private final Map<String, IngestCheck> byKey;

    public IngestCheckRegistry(List<IngestCheck> checks) {
        this.checks = List.copyOf(checks);
        this.byKey = this.checks.stream().collect(Collectors.toUnmodifiableMap(
                c -> c.definition().key(), c -> c));
    }

    public List<IngestCheck> checks() {
        return checks;
    }

    public IngestCheck require(String key) {
        IngestCheck check = byKey.get(key);
        if (check == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未知校验组件: " + key);
        }
        return check;
    }

    /** 依次运行启用中的组件，返回第一个拒绝原因；全部通过返回 null。 */
    public String evaluate(CheckContext context, Map<String, EffectiveCheck> configs) {
        for (IngestCheck check : checks) {
            EffectiveCheck config = configs.get(check.definition().key());
            if (config == null || !config.enabled()) {
                continue;
            }
            String rejection = check.check(context, config.params());
            if (rejection != null) {
                return rejection;
            }
        }
        return null;
    }
}
```

- [ ] **Step 5: 运行测试确认通过**

Run: `mvn -q -pl modules/wallora-pipeline test -Dtest=IngestChecksTest,IngestPipelineTest`
Expected: PASS（本 Task 未动管道，IngestPipelineTest 用 4 参 properties 原样通过）。

---

### Task 2: 配置存储（实体、仓储、解析服务）+ Flyway V11

**Files:**
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/domain/IngestCheckConfigEntity.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/query/IngestCheckConfigRepository.java`
- Create: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/IngestCheckConfigService.java`
- Create: `apps/server/src/main/resources/db/migration/V11__ingest_check_configs.sql`
- Test: `modules/wallora-pipeline/src/test/java/com/cycads/app/wallora/pipeline/service/IngestCheckConfigServiceTest.java`

- [ ] **Step 1: Flyway 迁移**

创建 `apps/server/src/main/resources/db/migration/V11__ingest_check_configs.sql`：

```sql
-- 入库校验组件配置（ingest_check_configs）：库内行覆盖组件默认值
--（默认值见代码 IngestCheck 定义 / yml wallora.ingest.*）。未配置的组件不落行、走默认。
create table if not exists ingest_check_configs (
    check_key  varchar(64) primary key,
    enabled    boolean     not null,
    params     jsonb       not null default '{}'::jsonb,
    updated_at timestamptz not null default now()
);

-- 新增权限点同步授予内置管理员角色（其余角色由运营在角色管理中自行勾选）
insert into sys_role_permissions (role_code, permission) values
    ('admin', 'ingest:checks-manage')
on conflict (role_code, permission) do nothing;
```

- [ ] **Step 2: 写失败测试 `IngestCheckConfigServiceTest`**

创建 `modules/wallora-pipeline/src/test/java/com/cycads/app/wallora/pipeline/service/IngestCheckConfigServiceTest.java`：

```java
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
        IngestProperties properties = new IngestProperties(1200, 0.85, 0, 20971520);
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
```

- [ ] **Step 3: 运行测试确认失败**

Run: `mvn -q -pl modules/wallora-pipeline test -Dtest=IngestCheckConfigServiceTest`
Expected: 编译失败（实体/仓储/服务不存在）。

- [ ] **Step 4: 实现实体、仓储、服务**

`IngestCheckConfigEntity.java`：

```java
package com.cycads.app.wallora.pipeline.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 入库校验组件配置（ingest_check_configs）：库内行覆盖组件默认值；未配置的组件不落行。 */
@Entity
@Table(name = "ingest_check_configs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IngestCheckConfigEntity {

    /** 组件 key，对应 IngestCheckRegistry 注册键。 */
    @Id
    @Column(name = "check_key", length = 64)
    private String checkKey;

    /** 是否启用。 */
    @Column(nullable = false)
    private boolean enabled;

    /** 完整参数集（整体替换写入，jsonb）。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> params = Map.of();

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static IngestCheckConfigEntity of(String checkKey, boolean enabled, Map<String, Object> params) {
        IngestCheckConfigEntity e = new IngestCheckConfigEntity();
        e.checkKey = checkKey;
        e.enabled = enabled;
        e.params = copy(params);
        e.updatedAt = OffsetDateTime.now();
        return e;
    }

    public void update(boolean enabled, Map<String, Object> params) {
        this.enabled = enabled;
        this.params = copy(params);
        this.updatedAt = OffsetDateTime.now();
    }

    private static Map<String, Object> copy(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(params));
    }
}
```

`IngestCheckConfigRepository.java`：

```java
package com.cycads.app.wallora.pipeline.query;

import com.cycads.app.wallora.pipeline.domain.IngestCheckConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IngestCheckConfigRepository extends JpaRepository<IngestCheckConfigEntity, String> {
}
```

`IngestCheckConfigService.java`：

```java
package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.domain.IngestCheckConfigEntity;
import com.cycads.app.wallora.pipeline.query.IngestCheckConfigRepository;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheck;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheckRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 校验组件配置：解析「库内行 > 组件默认值」的生效配置，并做带校验的写入。
 *
 * <p>PUT 语义：enabled/params 为 null 表示保持不变；params 一旦提供即整体替换
 * （必须是该组件全部定义参数的完整合法集合），只传 enabled 不触发参数校验。
 */
@Service
@RequiredArgsConstructor
public class IngestCheckConfigService {

    /** 管理端列表视图：元数据 + 生效值 + 默认值。 */
    public record CheckView(
            String key,
            String name,
            String description,
            boolean mandatory,
            boolean enabled,
            Map<String, Object> params,
            Map<String, Object> defaults,
            List<IngestCheck.ParamDef> paramDefs,
            OffsetDateTime updatedAt
    ) {
    }

    private final IngestCheckConfigRepository repository;
    private final IngestCheckRegistry registry;

    public List<CheckView> list() {
        Map<String, IngestCheckConfigEntity> rows = rowsByKey();
        return registry.checks().stream()
                .map(check -> toView(check, rows.get(check.definition().key())))
                .toList();
    }

    /** 每个批次开始时解析一次：库内配置覆盖组件默认值（缺行用默认）。 */
    public Map<String, IngestCheckRegistry.EffectiveCheck> effectiveConfigs() {
        Map<String, IngestCheckConfigEntity> rows = rowsByKey();
        Map<String, IngestCheckRegistry.EffectiveCheck> out = new LinkedHashMap<>();
        for (IngestCheck check : registry.checks()) {
            IngestCheckConfigEntity row = rows.get(check.definition().key());
            IngestCheck.CheckDefinition def = check.definition();
            boolean enabled = row != null ? row.isEnabled() : def.enabledByDefault();
            Map<String, Object> params = row != null && !row.getParams().isEmpty()
                    ? row.getParams() : defaultsOf(def);
            out.put(def.key(), new IngestCheckRegistry.EffectiveCheck(enabled, params));
        }
        return Collections.unmodifiableMap(out);
    }

    @Transactional
    public CheckView update(String key, Boolean enabled, Map<String, Object> params) {
        IngestCheck check = registry.require(key);
        IngestCheck.CheckDefinition def = check.definition();
        IngestCheckConfigEntity row = repository.findById(key).orElse(null);

        boolean newEnabled = enabled != null
                ? enabled
                : row != null ? row.isEnabled() : def.enabledByDefault();
        if (def.mandatory() && !newEnabled) {
            throw bad("该组件为入库前置条件，不可停用: " + key);
        }
        Map<String, Object> base = row != null ? row.getParams() : Map.<String, Object>of();
        Map<String, Object> newParams = params != null
                ? validateParams(def, params)
                : base.isEmpty() ? defaultsOf(def) : base;

        IngestCheckConfigEntity saved;
        if (row == null) {
            saved = repository.save(IngestCheckConfigEntity.of(key, newEnabled, newParams));
        } else {
            row.update(newEnabled, newParams);
            saved = repository.save(row);
        }
        return toView(check, saved);
    }

    private CheckView toView(IngestCheck check, IngestCheckConfigEntity row) {
        IngestCheck.CheckDefinition def = check.definition();
        Map<String, Object> defaults = defaultsOf(def);
        boolean enabled = row != null ? row.isEnabled() : def.enabledByDefault();
        Map<String, Object> params = row != null && !row.getParams().isEmpty() ? row.getParams() : defaults;
        return new CheckView(def.key(), def.name(), def.description(), def.mandatory(),
                enabled, params, defaults, def.params(),
                row != null ? row.getUpdatedAt() : null);
    }

    private Map<String, IngestCheckConfigEntity> rowsByKey() {
        return repository.findAll().stream()
                .collect(Collectors.toMap(IngestCheckConfigEntity::getCheckKey, e -> e));
    }

    static Map<String, Object> defaultsOf(IngestCheck.CheckDefinition def) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (IngestCheck.ParamDef param : def.params()) {
            out.put(param.name(), param.defaultValue());
        }
        return Collections.unmodifiableMap(out);
    }

    /** 整体替换校验：参数集合必须与定义完全对齐（不多不少），逐个做类型/范围检查。 */
    private Map<String, Object> validateParams(IngestCheck.CheckDefinition def, Map<String, Object> provided) {
        Set<String> known = def.params().stream()
                .map(IngestCheck.ParamDef::name)
                .collect(Collectors.toSet());
        for (String name : provided.keySet()) {
            if (!known.contains(name)) {
                throw bad("未知参数: " + name + "（组件 " + def.key() + "）");
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (IngestCheck.ParamDef param : def.params()) {
            Object value = provided.get(param.name());
            if (value == null) {
                throw bad("缺少参数: " + param.name());
            }
            out.put(param.name(), coerce(def, param, value));
        }
        return Collections.unmodifiableMap(out);
    }

    private Object coerce(IngestCheck.CheckDefinition def, IngestCheck.ParamDef param, Object value) {
        if (!(value instanceof Number number)) {
            throw bad("参数 " + param.name() + " 必须是数字: " + value);
        }
        double v = number.doubleValue();
        if (param.min() != null && v < param.min().doubleValue()) {
            throw bad("参数 " + param.name() + " 不能小于 " + param.min());
        }
        if (param.max() != null && v > param.max().doubleValue()) {
            throw bad("参数 " + param.name() + " 不能大于 " + param.max());
        }
        return switch (param.type()) {
            case "int" -> number.intValue();
            case "long" -> number.longValue();
            case "double" -> number.doubleValue();
            default -> throw bad("未知参数类型: " + param.type() + "（组件 " + def.key() + "）");
        };
    }

    private static BusinessException bad(String message) {
        return new BusinessException(ErrorCode.BAD_REQUEST, message);
    }
}
```

- [ ] **Step 5: 运行测试确认通过**

Run: `mvn -q -pl modules/wallora-pipeline test -Dtest=IngestCheckConfigServiceTest`
Expected: PASS（8 个测试全绿）。

---

### Task 3: IngestPipeline 接入校验链

**Files:**
- Modify: `modules/wallora-pipeline/src/main/java/com/cycads/app/wallora/pipeline/service/IngestPipeline.java`
- Modify: `modules/wallora-pipeline/src/test/java/com/cycads/app/wallora/pipeline/service/IngestPipelineTest.java`

- [ ] **Step 1: 更新 IngestPipelineTest 的装配（失败测试）**

`IngestPipelineTest.java` 的 `setUp()`（107–108 行）替换为：

```java
        ImageDraftMapper mapper = Mappers.getMapper(ImageDraftMapper.class);
        IngestProperties properties = new IngestProperties(1200, 0.85, 0, 20971520);
        IngestCheckRegistry checkRegistry = new IngestCheckRegistry(List.of(
                new com.cycads.app.wallora.pipeline.service.checks.RightsPresentCheck(),
                new com.cycads.app.wallora.pipeline.service.checks.DimensionsValidCheck(),
                new com.cycads.app.wallora.pipeline.service.checks.MinLongSideCheck(properties),
                new com.cycads.app.wallora.pipeline.service.checks.MinAspectRatioCheck(properties),
                new com.cycads.app.wallora.pipeline.service.checks.FileSizeCheck(properties)));
        IngestCheckConfigRepository checkConfigRepository = mock(IngestCheckConfigRepository.class);
        when(checkConfigRepository.findAll()).thenReturn(List.of());
        IngestCheckConfigService checkConfigService =
                new IngestCheckConfigService(checkConfigRepository, checkRegistry);
        pipeline = new IngestPipeline(registry, sourceRepository, batchRepository, itemRepository,
                imageRepository, storageService, properties, mapper, tagService, categoryService,
                checkRegistry, checkConfigService);
```

顶部 import 增加：

```java
import com.cycads.app.wallora.pipeline.query.IngestCheckConfigRepository;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheckRegistry;
```

（空库 → 全组件用默认阈值，等价于拆链前行为；`rejectsLowResolutionAtVerifyStageWithoutPersistingImage` 与 `rejectsLandscapeBelowAspectRatio` 两个用例就是等价性断言。）

- [ ] **Step 2: 运行测试确认失败**

Run: `mvn -q -pl modules/wallora-pipeline test -Dtest=IngestPipelineTest`
Expected: 编译失败（IngestPipeline 构造器还没有新参数）。

- [ ] **Step 3: 修改 IngestPipeline**

`IngestPipeline.java` 三处修改：

(a) import 区增加：

```java
import com.cycads.app.wallora.pipeline.service.checks.CheckContext;
import com.cycads.app.wallora.pipeline.service.checks.IngestCheckRegistry;
```

(b) 字段区（`private final CategoryService categoryService;` 之后）增加：

```java
    private final IngestCheckRegistry checkRegistry;
    private final IngestCheckConfigService checkConfigService;
```

(c) `ingest()` 方法中（210–215 行）：

旧代码：

```java
        String rejection = verify(normalized);
        if (rejection != null) {
            item.fail(rejection);
            itemRepository.save(item);
            return Outcome.FAILED;
        }
```

新代码：

```java
        String rejection = checkRegistry.evaluate(
                new CheckContext(normalized, asset), checkConfigService.effectiveConfigs());
        if (rejection != null) {
            item.fail(rejection);
            itemRepository.save(item);
            return Outcome.FAILED;
        }
```

(d) 删除整个 `verify` 方法（254–270 行，含其 javadoc）。

- [ ] **Step 4: 全模块测试通过**

Run: `mvn -q -pl modules/wallora-pipeline -am test`
Expected: PASS（含 IngestPipelineTest 全部用例、checks 测试、配置服务测试）。
收尾检查：`grep -rn "new IngestPipeline(" --include=*.java modules apps` 确认没有其它手工构造点（应只剩测试里这一处）。

---

### Task 4: 管理端 API（权限点 + 控制器 + 测试）

**Files:**
- Modify: `modules/wallora-account/src/main/java/com/cycads/app/wallora/account/service/PermissionCatalog.java:27` 之后
- Create: `apps/server/src/main/java/com/cycads/app/wallora/api/ingest/AdminIngestCheckController.java`
- Test: `apps/server/src/test/java/com/cycads/app/wallora/api/ingest/AdminIngestCheckControllerTest.java`

- [ ] **Step 1: 登记权限点**

`PermissionCatalog.java` 的 DEFS 列表中，`sources:manage` 行之后插入：

```java
            new Def("ingest:checks-manage", "采集任务", "校验组件", "配置入库校验组件的启停与参数"),
```

- [ ] **Step 2: 写失败测试 `AdminIngestCheckControllerTest`**

创建 `apps/server/src/test/java/com/cycads/app/wallora/api/ingest/AdminIngestCheckControllerTest.java`：

```java
package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.api.system.GlobalExceptionHandler;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.service.IngestCheckConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminIngestCheckControllerTest {

    private IngestCheckConfigService checkConfigService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        checkConfigService = mock(IngestCheckConfigService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AdminIngestCheckController(checkConfigService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static IngestCheckConfigService.CheckView viewOf(String key) {
        return new IngestCheckConfigService.CheckView(
                key, "最小长边", "描述", false, true,
                Map.of("min-long-side", 1200), Map.of("min-long-side", 1200),
                List.of(), OffsetDateTime.now());
    }

    @Test
    void listsChecks() throws Exception {
        when(checkConfigService.list()).thenReturn(List.of(viewOf("min-long-side")));

        mvc.perform(get("/api/admin/ingest/checks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].key").value("min-long-side"))
                .andExpect(jsonPath("$.data[0].enabled").value(true));
    }

    @Test
    void updatesCheck() throws Exception {
        when(checkConfigService.update(eq("min-long-side"), isNull(), any()))
                .thenReturn(viewOf("min-long-side"));

        mvc.perform(put("/api/admin/ingest/checks/min-long-side")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"params\":{\"min-long-side\":960}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("min-long-side"));
    }

    @Test
    void invalidPayloadMapsTo400() throws Exception {
        when(checkConfigService.update(anyString(), any(), any()))
                .thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "缺少参数: min-long-side"));

        mvc.perform(put("/api/admin/ingest/checks/min-long-side")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"params\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    void endpointsAreGuardedByChecksManagePermission() {
        // standalone MockMvc 不注册 PermissionInterceptor，这里直接断言注解
        var listMethod = ReflectionTestUtils.findMethod(AdminIngestCheckController.class, "list");
        var updateMethod = ReflectionTestUtils.findMethod(AdminIngestCheckController.class,
                "update", String.class, AdminIngestCheckController.UpdateCheckRequest.class);
        assertThat(listMethod.getAnnotation(RequirePermission.class).value())
                .containsExactly("ingest:checks-manage");
        assertThat(updateMethod.getAnnotation(RequirePermission.class).value())
                .containsExactly("ingest:checks-manage");
    }
}
```

注意：`GlobalExceptionHandler` 对 `BusinessException` 的 HTTP 状态映射若与 ErrorCode 内状态不一致，以现有处理器为准（`$.code` 断言用 `ErrorCode.BAD_REQUEST.code()`=40000）。

- [ ] **Step 3: 运行测试确认失败**

Run: `mvn -q -pl apps/server test -Dtest=AdminIngestCheckControllerTest`
Expected: 编译失败（控制器不存在）。

- [ ] **Step 4: 实现控制器**

创建 `apps/server/src/main/java/com/cycads/app/wallora/api/ingest/AdminIngestCheckController.java`：

```java
package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.pipeline.service.IngestCheckConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 管理端 · 入库校验组件。元数据由代码注册表下发，启停与参数写入 ingest_check_configs，
 * 保存即生效（管道下次批次读取新值）。
 */
@RestController
@RequestMapping("/api/admin/ingest/checks")
@RequiredArgsConstructor
public class AdminIngestCheckController {

    private final IngestCheckConfigService checkConfigService;

    @GetMapping
    @RequirePermission("ingest:checks-manage")
    public ApiResponse<List<IngestCheckConfigService.CheckView>> list() {
        return ApiResponse.ok(checkConfigService.list());
    }

    @PutMapping("/{key}")
    @RequirePermission("ingest:checks-manage")
    public ApiResponse<IngestCheckConfigService.CheckView> update(
            @PathVariable String key, @RequestBody UpdateCheckRequest request) {
        return ApiResponse.ok(checkConfigService.update(key, request.enabled(), request.params()));
    }

    /** 修改组件：字段为 null 表示保持不变；params 提供时整体替换并全量校验。 */
    public record UpdateCheckRequest(Boolean enabled, Map<String, Object> params) {
    }
}
```

- [ ] **Step 5: 服务器模块测试通过**

Run: `mvn -q -pl apps/server -am test`
Expected: PASS（含新控制器测试、AdminControllersTest、ArchUnit ModuleBoundaryTest、Flyway 迁移在测试上下文可应用）。

---

### Task 5: 契约与文档

**Files:**
- Modify: `contracts/openapi.yaml`
- Modify: `docs/api/admin-ingest.md`
- Modify: `apps/server/src/main/resources/application.yml`（可选注释）

- [ ] **Step 1: openapi.yaml 增补**

在 `  /api/admin/ingest/batches/{id}/items:` 块结束后（该块最后一个 `          $ref: '#/components/responses/Error'` 行之后、下一个路径之前）插入：

```yaml
  /api/admin/ingest/checks:
    get:
      tags: [admin-ingest]
      summary: 列出全部入库校验组件（元数据 + 生效配置 + 默认值）
      security: [{ bearerAuth: [] }]
      responses:
        '200':
          description: 校验组件列表
          content:
            application/json:
              schema: { $ref: '#/components/schemas/CheckListResponse' }
        '401':
          $ref: '#/components/responses/Error'
        '403':
          $ref: '#/components/responses/Error'
  /api/admin/ingest/checks/{key}:
    put:
      tags: [admin-ingest]
      summary: 修改校验组件（字段缺省表示不变；params 提供时整体替换并全量校验）
      security: [{ bearerAuth: [] }]
      parameters:
        - name: key
          in: path
          required: true
          schema: { type: string }
      requestBody:
        required: true
        content:
          application/json:
            schema: { $ref: '#/components/schemas/UpdateCheckRequest' }
      responses:
        '200':
          description: 已更新
          content:
            application/json:
              schema: { $ref: '#/components/schemas/CheckResponse' }
        '400':
          $ref: '#/components/responses/Error'
        '401':
          $ref: '#/components/responses/Error'
        '403':
          $ref: '#/components/responses/Error'
        '404':
          $ref: '#/components/responses/Error'
```

在 `components.schemas` 中（找 `BatchListResponse` 等同风格 schema 附近）追加：

```yaml
    CheckListResponse:
      type: object
      properties:
        code: { type: integer }
        message: { type: string }
        data: { type: array, items: { $ref: '#/components/schemas/CheckView' } }
    CheckResponse:
      type: object
      properties:
        code: { type: integer }
        message: { type: string }
        data: { $ref: '#/components/schemas/CheckView' }
    CheckView:
      type: object
      properties:
        key: { type: string }
        name: { type: string }
        description: { type: string }
        mandatory: { type: boolean }
        enabled: { type: boolean }
        params: { type: object, additionalProperties: true }
        defaults: { type: object, additionalProperties: true }
        paramDefs: { type: array, items: { $ref: '#/components/schemas/CheckParamDef' } }
        updatedAt: { type: string, format: date-time, nullable: true }
    CheckParamDef:
      type: object
      properties:
        name: { type: string }
        type: { type: string, enum: [int, long, double] }
        defaultValue: { type: number }
        min: { type: number, nullable: true }
        max: { type: number, nullable: true }
    UpdateCheckRequest:
      type: object
      properties:
        enabled: { type: boolean }
        params: { type: object, additionalProperties: true }
```

- [ ] **Step 2: 重新生成前端类型**

Run: `cd apps/admin-web && npm run gen:api`
Expected: `src/services/api-types.ts` 更新（git diff 应出现 CheckView 等类型），命令退出码 0。

- [ ] **Step 3: docs/api/admin-ingest.md 增补**

在「## 采集」小节之前插入新小节：

```markdown
## 入库校验组件

### `GET /api/admin/ingest/checks`

返回全部校验组件：元数据（key/名称/描述/是否 mandatory/参数定义）+ 当前生效值（enabled/params）+ 默认值（defaults）。

```json
{
  "code": 0,
  "data": [
    {
      "key": "min-long-side",
      "name": "最小长边",
      "description": "长边低于阈值拒绝入库；做 1080p 派生建议 ≥ 1200",
      "mandatory": false,
      "enabled": true,
      "params": { "min-long-side": 1200 },
      "defaults": { "min-long-side": 1200 },
      "paramDefs": [
        { "name": "min-long-side", "type": "int", "defaultValue": 1200, "min": 1, "max": null }
      ],
      "updatedAt": null
    }
  ]
}
```

- 组件清单（v1）：`rights-present`（权利位检查）、`dimensions-valid`（尺寸合法性）为入库前置条件，mandatory=true 不可停用；`min-long-side`、`min-aspect-ratio`、`file-size` 可停用、可配参数。
- 生效优先级：库内 `ingest_check_configs` 行 > 组件默认值（绑定 yml `wallora.ingest.*`）。

### `PUT /api/admin/ingest/checks/{key}`

```json
{ "enabled": false }
```

```json
{ "params": { "min-long-side": 960, "min-aspect-ratio": 0.8 } }
```

- 字段为 `null`（缺省）表示保持不变；`params` 一旦提供即**整体替换**：必须是该组件全部定义参数的完整合法集合，类型/范围/缺参都会 400 且不落库。
- 只传 `enabled`（行内开关场景）不触发参数校验。
- mandatory 组件传 `enabled=false` → 400。未知 key → 400。
- 保存后立即生效，无需重启。
```

- [ ] **Step 4: application.yml 注释补充（可选但建议）**

`apps/server/src/main/resources/application.yml` 的 `min-aspect-ratio: 0.85` 行后追加两行注释掉的示例：

```yaml
    min-long-side: 1200
    min-aspect-ratio: 0.85
    # 文件大小校验（ingest 校验组件 file-size 的默认值）：
    # min-file-bytes: 0          # 0 = 不限制最小
    # max-file-bytes: 20971520   # 20MB，防止超大原图撑爆存储
```

---

### Task 6: admin-web 校验组件页

**Files:**
- Create: `apps/admin-web/src/services/ingestChecks.ts`
- Create: `apps/admin-web/src/pages/ingest/ChecksPage.tsx`
- Modify: `apps/admin-web/src/App.tsx`
- Modify: `apps/admin-web/src/routes/PermissionRoute.tsx`
- Modify: `apps/admin-web/src/layouts/AdminLayout.tsx`

- [ ] **Step 1: 服务层 `services/ingestChecks.ts`**

```ts
import type { components } from './api-types';
import { request } from './http';

export type CheckView = components['schemas']['CheckView'];
export type CheckParamDef = components['schemas']['CheckParamDef'];
export type UpdateCheckRequest = components['schemas']['UpdateCheckRequest'];

export async function listChecks(): Promise<CheckView[]> {
  return request<CheckView[]>('/api/admin/ingest/checks');
}

export async function updateCheck(key: string, body: UpdateCheckRequest): Promise<CheckView> {
  return request<CheckView>(`/api/admin/ingest/checks/${encodeURIComponent(key)}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}
```

- [ ] **Step 2: 页面 `pages/ingest/ChecksPage.tsx`**

```tsx
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  App,
  Button,
  Form,
  InputNumber,
  Modal,
  Space,
  Switch,
  Table,
  Tag,
  Typography,
  type TableProps,
} from 'antd';
import { useState } from 'react';
import PageHeader from '../../components/PageHeader';
import type { CheckView } from '../../services/ingestChecks';
import { listChecks, updateCheck } from '../../services/ingestChecks';
import { errorMessage } from '../../shared/format';

/** 入库校验组件：启停与参数的全局配置，库内配置覆盖 yml/properties 默认值、保存即生效。 */
export default function ChecksPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<CheckView | null>(null);
  const [form] = Form.useForm<Record<string, number>>();

  const checksQuery = useQuery({ queryKey: ['ingest-checks'], queryFn: listChecks });

  const invalidate = () => void queryClient.invalidateQueries({ queryKey: ['ingest-checks'] });

  const toggleMutation = useMutation({
    mutationFn: (vars: { key: string; enabled: boolean }) =>
      updateCheck(vars.key, { enabled: vars.enabled }),
    onSuccess: (_data, vars) => {
      message.success(vars.enabled ? '组件已启用' : '组件已停用');
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const paramsMutation = useMutation({
    mutationFn: (vars: { key: string; params: Record<string, number> }) =>
      updateCheck(vars.key, { params: vars.params }),
    onSuccess: () => {
      message.success('参数已保存');
      setEditing(null);
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const openParams = (record: CheckView) => {
    const values: Record<string, number> = {};
    for (const def of record.paramDefs ?? []) {
      values[def.name] = (record.params?.[def.name] ?? def.defaultValue ?? 0) as number;
    }
    form.setFieldsValue(values);
    setEditing(record);
  };

  const saveParams = async () => {
    if (!editing) return;
    const values = await form.validateFields();
    paramsMutation.mutate({ key: editing.key, params: values });
  };

  const columns: TableProps<CheckView>['columns'] = [
    {
      title: '组件名称',
      dataIndex: 'name',
      key: 'name',
      width: 220,
      render: (value: string, record) => (
        <Space size={8}>
          <Typography.Text strong>{value}</Typography.Text>
          {record.mandatory ? <Tag>不可停用</Tag> : null}
        </Space>
      ),
    },
    {
      title: '组件描述',
      dataIndex: 'description',
      key: 'description',
      render: (value: string) => <Typography.Text type="secondary">{value}</Typography.Text>,
    },
    {
      title: '组件状态',
      key: 'state',
      width: 240,
      align: 'right',
      render: (_value, record) => (
        <Space size={16}>
          {(record.paramDefs ?? []).length > 0 ? (
            <Button
              type="link"
              size="small"
              onClick={() => openParams(record)}
              style={{ paddingInline: 0 }}
            >
              参数
            </Button>
          ) : null}
          <Space size={6}>
            <Switch
              checked={record.enabled}
              size="small"
              disabled={record.mandatory}
              loading={toggleMutation.isPending && toggleMutation.variables?.key === record.key}
              onChange={(checked) => toggleMutation.mutate({ key: record.key, enabled: checked })}
              aria-label={`${record.enabled ? '停用' : '启用'}组件 ${record.name}`}
            />
            <Typography.Text type={record.enabled ? undefined : 'secondary'} style={{ fontSize: 13 }}>
              {record.enabled ? '启用' : '停用'}
            </Typography.Text>
          </Space>
        </Space>
      ),
    },
  ];

  return (
    <div className="admin-page" aria-labelledby="checks-title">
      <PageHeader
        title="校验组件"
        titleId="checks-title"
        description="配置图片入库前的校验组件：停用的组件不参与校验；参数修改立即生效并覆盖 yml 默认值（未配置过参数的组件走默认）。"
      />

      <div className="table-card">
        <Table<CheckView>
          rowKey="key"
          size="middle"
          columns={columns}
          dataSource={checksQuery.data ?? []}
          loading={checksQuery.isPending}
          pagination={false}
          locale={{
            emptyText: checksQuery.isError
              ? `加载失败：${errorMessage(checksQuery.error)}`
              : '加载中…',
          }}
        />
      </div>

      <Modal
        title={editing ? `${editing.name} · 参数` : '参数'}
        open={editing != null}
        onCancel={() => setEditing(null)}
        onOk={() => void saveParams()}
        okText="保存"
        cancelText="取消"
        confirmLoading={paramsMutation.isPending}
        destroyOnHidden
      >
        <Form form={form} layout="vertical" style={{ marginTop: 12 }}>
          {(editing?.paramDefs ?? []).map((def) => (
            <Form.Item
              key={def.name}
              name={def.name}
              label={`${def.name}（默认 ${def.defaultValue}）`}
              rules={[
                { required: true, message: `请输入 ${def.name}` },
                ...(def.min != null ? [{ type: 'number', min: def.min as number, message: `不能小于 ${def.min}` } as const] : []),
                ...(def.max != null ? [{ type: 'number', max: def.max as number, message: `不能大于 ${def.max}` } as const] : []),
              ]}
            >
              <InputNumber style={{ width: '100%' }} precision={def.type === 'double' ? 4 : 0} />
            </Form.Item>
          ))}
        </Form>
      </Modal>
    </div>
  );
}
```

- [ ] **Step 3: 三处登记**

`App.tsx`：文件顶部 import 区加 `import ChecksPage from './pages/ingest/ChecksPage';`，并在 `/ingest/batches` 路由行后加：

```tsx
          <Route path="/ingest/checks" element={<PermissionRoute permissions={['ingest:checks-manage']}><ChecksPage /></PermissionRoute>} />
```

`PermissionRoute.tsx` 的 ORDERED_ROUTES：`/ingest/batches` 行后加：

```ts
  { path: '/ingest/checks', permissions: ['ingest:checks-manage'] },
```

`AdminLayout.tsx`：ROUTE_META 加 `'/ingest/checks': { group: '采集中心', title: '校验组件' },`；MENU_DEFS 的「采集中心」children 在采集任务项后加：

```tsx
      {
        key: '/ingest/checks',
        icon: <SafetyCertificateOutlined />,
        label: '校验组件',
        permission: ['ingest:checks-manage'],
      },
```

（`SafetyCertificateOutlined` 已在 AdminLayout 的 icon import 列表中，无需新增 import。）

- [ ] **Step 4: 前端构建通过**

Run: `cd apps/admin-web && npm run build`
Expected: tsc 无报错 + vite build 成功。

---

### Task 7: 采集任务页布局优化

> **2026-12-16 后续：已按用户要求重做。** 最初实现误解了需求（把发起采集表单置顶占满一行并删掉步骤条），用户澄清"平均占满一行"指的是**四步流程条**。最终方案（保留旧版页面结构）：① `.ingest-step` 加 `flex: 1 1 200px` 让步骤条平均铺满整行；② 统计卡加 `stat-hint` 提示行（采集日志→进行中 n 批、累计发现→覆盖 n 个图源、累计入库→共发现 n 张、失败条目→点击查看失败原因），与工作台卡片观感一致。本 Task 的原始步骤留档如下，不再执行。

**Files:**
- Modify: `apps/admin-web/src/pages/ingest/BatchesPage.tsx`
- Modify: `apps/admin-web/src/app/global.css`（删除 ingest-steps 样式块）

- [ ] **Step 1: 结构调整**

`BatchesPage.tsx`：

(a) 删除 `FLOW_STEPS` 常量（53–58 行）与 `.ingest-steps` 整个 JSX 块（327–338 行）。

(b) 把「发起采集任务」`<Card className="run-card">` 整块（407–479 行）移动到统计卡 `<Row className="stat-grid">` 之前。调整 run-form 各 Form.Item 的 style，单行铺满：

```tsx
          <Form.Item
            label="图源"
            name="source"
            rules={[{ required: true, message: '请选择图源' }]}
            style={{ minWidth: 280 }}
          >
```

关键词 Form.Item：`style={{ minWidth: 220, flex: '1 1 240px' }}`，内部 `<Input style={{ width: '100%' }} ... />`。
归入分类 Form.Item：`style={{ minWidth: 220 }}`。
最多处理 InputNumber：`style={{ width: 112 }}`。
`useTableScrollY(118)` 改为 `useTableScrollY(100)`（页面顶部少了步骤条）。

(c) 统计卡加提示行（对齐工作台 StatCards 观感）。在 `totals` useMemo 后加：

```tsx
  const runningCount = batches.filter((batch) => !batch.finishedAt).length;
  const sourceCount = new Set(batches.map((batch) => batch.sourceId)).size;
```

四张卡片的 JSX 各加 `<div className="stat-hint">…</div>`（放在 stat-value 之后）：

- 采集日志：`{runningCount > 0 ? `进行中 ${runningCount} 批` : '当前无进行中批次'}`
- 累计发现：`覆盖 ${sourceCount} 个图源`
- 累计入库：`共发现 ${totals.discovered} 张`
- 失败条目：`{totals.failed > 0 ? '点击查看失败原因' : '暂无失败'}`

- [ ] **Step 2: global.css 清理**

删除 `apps/admin-web/src/app/global.css` 3303–3359 行的整块注释与样式（`/* ---------- 采集任务流程与结果 ---------- */` 起，到 `.ingest-step-arrow { … }` 结束）。**保留**其后的 `.batch-*` 样式（BatchItemsDrawer 仍在用）。`grep -n "ingest-step" apps/admin-web/src/app/global.css` 应无输出。

- [ ] **Step 3: 前端构建通过**

Run: `cd apps/admin-web && npm run build`
Expected: 成功。

- [ ] **Step 4: 人工目测（本地起服务）**

Run: `cd apps/admin-web && npm run dev`
核对：① 发起采集表单在页面顶部、单行铺满；② 统计卡有提示行；③ 无步骤条；④ 日志表格高度合适无双层滚动条；⑤ `/ingest/checks` 页面形态与参考截图一致（三列、行内开关可保存、参数弹窗可改阈值）。目测后停止 dev server。

---

## 完工检查清单

- [ ] `mvn -q -pl modules/wallora-pipeline -am test` 全绿
- [ ] `mvn -q -pl apps/server -am test` 全绿（含 ArchUnit、Flyway）
- [ ] `cd apps/admin-web && npm run build` 通过
- [ ] `git status` 核对：改动仅限本计划列出的文件；按用户 git 纪律不主动提交
