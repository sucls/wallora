package com.cycads.app.wallora;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 模块边界守卫（方案 4.1）：把「依赖单向、实体不出边界、apps 不放业务」从口头约定变成构建期检查。
 *
 * <p>任一条违规都会让 `mvn test` 失败，而不是等到 code review 才发现。
 */
@AnalyzeClasses(packages = "com.cycads.app.wallora", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundaryTest {

    /** common 是最底层共享内核，不得反向依赖任何业务模块或接入层。 */
    @ArchTest
    static final ArchRule commonIsBottomKernel = noClasses()
            .that().resideInAPackage("..common..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..content..", "..ingest..", "..account..", "..quota..", "..storage..", "..api..", "..web..");

    /** 业务模块之间互不直接依赖（需要数据时走对方服务）。 */
    @ArchTest
    static final ArchRule contentIsIndependent = noClasses()
            .that().resideInAPackage("..content..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..ingest..", "..account..", "..quota..", "..storage..");

    @ArchTest
    static final ArchRule ingestIsIndependent = noClasses()
            .that().resideInAPackage("..ingest..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..content..", "..account..", "..quota..", "..storage..");

    @ArchTest
    static final ArchRule accountIsIndependent = noClasses()
            .that().resideInAPackage("..account..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..content..", "..ingest..", "..quota..");

    @ArchTest
    static final ArchRule quotaIsIndependent = noClasses()
            .that().resideInAPackage("..quota..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..content..", "..ingest..", "..account..");

    /** 编排层（pipeline）位于业务模块之上，任何下层模块不得反向依赖它。 */
    @ArchTest
    static final ArchRule pipelineIsTopOfBusinessModules = noClasses()
            .that().resideInAnyPackage("..content..", "..ingest..", "..account..", "..quota..", "..storage..")
            .should().dependOnClassesThat().resideInAPackage("..pipeline..");

    /** 接入层（Controller）不得直接依赖仓储，只能走各模块的服务。 */
    @ArchTest
    static final ArchRule apiMustNotTouchRepositories = noClasses()
            .that().resideInAPackage("..api..")
            .should().dependOnClassesThat().resideInAnyPackage("..query..");
}
