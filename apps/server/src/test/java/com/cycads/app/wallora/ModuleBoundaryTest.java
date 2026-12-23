package com.cycads.app.wallora;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 模块边界守卫（方案 4.1）：把「依赖单向、实体不出边界、apps 不放业务」从口头约定变成构建期检查。
 *
 * <p>模块一律用完整根包（{@code com.cycads.app.wallora.<module>..}）匹配，
 * 避免与 {@code api.content}、{@code api.ingest} 这类接入层子包重名误判。
 * 任一条违规都会让 `mvn test` 失败，而不是等到 code review 才发现。
 */
@AnalyzeClasses(packages = "com.cycads.app.wallora", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundaryTest {

    private static final String COMMON = "com.cycads.app.wallora.common..";
    private static final String CONTENT = "com.cycads.app.wallora.content..";
    private static final String INGEST = "com.cycads.app.wallora.ingest..";
    private static final String ACCOUNT = "com.cycads.app.wallora.account..";
    private static final String QUOTA = "com.cycads.app.wallora.quota..";
    private static final String STORAGE = "com.cycads.app.wallora.storage..";
    private static final String PIPELINE = "com.cycads.app.wallora.pipeline..";
    private static final String RELEASE = "com.cycads.app.wallora.release..";
    private static final String API = "com.cycads.app.wallora.api..";
    private static final String WEB = "com.cycads.app.wallora.web..";

    // ingest 模块内部分层（方案 4.1 的模块内版本）：spi/model → 内核，support/http/json → 基础设施，
    // adapter.* → 实现层，config → 配置加载层（单向依赖实现层）。
    private static final String ING_SPI = "com.cycads.app.wallora.ingest.spi..";
    private static final String ING_MODEL = "com.cycads.app.wallora.ingest.model..";
    private static final String ING_CONFIG = "com.cycads.app.wallora.ingest.config..";
    private static final String ING_SUPPORT = "com.cycads.app.wallora.ingest.support..";
    private static final String ING_ADAPTER = "com.cycads.app.wallora.ingest.adapter..";
    private static final String ING_HTTP = "com.cycads.app.wallora.ingest.adapter.api.http..";
    private static final String ING_JSON = "com.cycads.app.wallora.ingest.adapter.api.json..";
    private static final String ING_BUILTIN = "com.cycads.app.wallora.ingest.adapter.api.builtin..";
    private static final String ING_SITE = "com.cycads.app.wallora.ingest.adapter.site..";
    private static final String ING_DIRECTORY = "com.cycads.app.wallora.ingest.adapter.directory..";

    /** common 是最底层共享内核，不得反向依赖任何业务模块或接入层。 */
    @ArchTest
    static final ArchRule commonIsBottomKernel = noClasses()
            .that().resideInAPackage(COMMON)
            .should().dependOnClassesThat().resideInAnyPackage(
                    CONTENT, INGEST, ACCOUNT, QUOTA, STORAGE, PIPELINE, RELEASE, API, WEB);

    /** 业务模块之间互不直接依赖（需要数据时走对方服务）。 */
    @ArchTest
    static final ArchRule contentIsIndependent = noClasses()
            .that().resideInAPackage(CONTENT)
            .should().dependOnClassesThat().resideInAnyPackage(INGEST, ACCOUNT, QUOTA, STORAGE);

    @ArchTest
    static final ArchRule ingestIsIndependent = noClasses()
            .that().resideInAPackage(INGEST)
            .should().dependOnClassesThat().resideInAnyPackage(CONTENT, ACCOUNT, QUOTA, STORAGE);

    @ArchTest
    static final ArchRule accountIsIndependent = noClasses()
            .that().resideInAPackage(ACCOUNT)
            .should().dependOnClassesThat().resideInAnyPackage(CONTENT, INGEST, QUOTA, RELEASE);

    /** 应用发布只依赖 common / storage，不依赖内容与采集业务模块。 */
    @ArchTest
    static final ArchRule releaseIsIndependent = noClasses()
            .that().resideInAPackage(RELEASE)
            .should().dependOnClassesThat().resideInAnyPackage(CONTENT, INGEST, ACCOUNT, QUOTA, PIPELINE);

    @ArchTest
    static final ArchRule quotaIsIndependent = noClasses()
            .that().resideInAPackage(QUOTA)
            .should().dependOnClassesThat().resideInAnyPackage(CONTENT, INGEST, ACCOUNT);

    /** 编排层（pipeline）位于业务模块之上，任何下层模块不得反向依赖它。 */
    @ArchTest
    static final ArchRule pipelineIsTopOfBusinessModules = noClasses()
            .that().resideInAnyPackage(CONTENT, INGEST, ACCOUNT, QUOTA, STORAGE)
            .should().dependOnClassesThat().resideInAPackage(PIPELINE);

    /** 接入层（Controller）不得直接依赖仓储，只能走各模块的服务。 */
    @ArchTest
    static final ArchRule apiMustNotTouchRepositories = noClasses()
            .that().resideInAPackage(API)
            .should().dependOnClassesThat().resideInAnyPackage("..query..");

    /** ingest 内核（spi / model）不得被实现层、配置层与工具层反向污染。 */
    @ArchTest
    static final ArchRule ingestKernelIsIndependent = noClasses()
            .that().resideInAnyPackage(ING_SPI, ING_MODEL)
            .should().dependOnClassesThat().resideInAnyPackage(ING_CONFIG, ING_ADAPTER, ING_SUPPORT);

    /** ingest 基础设施（support / api.http / api.json）位于最底层，不得依赖内核、配置或适配器实现。 */
    @ArchTest
    static final ArchRule ingestInfrastructureIsBottom = noClasses()
            .that().resideInAnyPackage(ING_SUPPORT, ING_HTTP, ING_JSON)
            .should().dependOnClassesThat().resideInAnyPackage(
                    ING_SPI, ING_MODEL, ING_CONFIG, ING_BUILTIN, ING_SITE, ING_DIRECTORY);

    /** 配置层单向依赖实现层：适配器实现不得反向依赖 config，避免形成环。 */
    @ArchTest
    static final ArchRule ingestAdaptersDoNotDependOnConfig = noClasses()
            .that().resideInAPackage(ING_ADAPTER)
            .should().dependOnClassesThat().resideInAPackage(ING_CONFIG);
}
