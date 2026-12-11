package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import io.agentscope.core.skill.repository.ClasspathSkillRepository;
import io.agentscope.core.skill.repository.postgresql.PostgresSkillRepository;
import io.agentscope.extensions.postgresql.state.PostgresAgentStateStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 {@link HarnessAgentConfiguration} 中 PG 存储/技能仓库在 Spring Boot 自动配置的 {@link DataSource}
 * 存在时能正确装配，不会因条件注解评估时序导致静默降级。
 * <p>
 * 只拉起与 DataSource 直接相关的 bean（{@code postgresSkillRepository}、
 * {@code postgresAgentStateStore}、{@code overlaySkillCatalog}），
 * 不装配 {@code harnessAgent}（它的依赖链太重，且不在本测试的关注范围内）。
 * <p>
 * 修复前（{@code @ConditionalOnBean(DataSource.class)}）本测试第一个 case 会失败：
 * 条件评估时 {@link DataSourceAutoConfiguration} 的 BeanDefinition 尚未注册。
 * <p>
 * 对应 tasks 5.9。
 */
class HarnessAgentConfigurationWiringTest {

    private final ApplicationContextRunner withDataSource = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class))
            .withUserConfiguration(PgBeanSlice.class)
            .withPropertyValues(
                    "spring.datasource.url=jdbc:h2:mem:agent_wiring_"
                            + System.nanoTime()
                            + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
                            + ";DATABASE_TO_LOWER=TRUE"
                            + ";CASE_INSENSITIVE_IDENTIFIERS=TRUE"
                            + ";INIT=RUNSCRIPT FROM 'classpath:h2-agentscope-init.sql'",
                    "spring.datasource.driver-class-name=org.h2.Driver",
                    "spring.datasource.username=sa",
                    "spring.datasource.password="
            );

    private final ApplicationContextRunner withoutDataSource = new ApplicationContextRunner()
            .withUserConfiguration(PgBeanSliceNoDs.class);

    @Test
    void dataSourcePresentWiresPostgresBeans() {
        withDataSource.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(PostgresAgentStateStore.class);
            assertThat(ctx).hasSingleBean(PostgresSkillRepository.class);
            assertThat(ctx).hasSingleBean(OverlaySkillCatalog.class);

            OverlaySkillCatalog catalog = ctx.getBean(OverlaySkillCatalog.class);
            assertThat(catalog.runtime())
                    .as("runtime skill repository must not be null when DataSource is available")
                    .isNotNull();
        });
    }

    @Test
    void noDataSourceOmitsPostgresBeans() {
        withoutDataSource.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).doesNotHaveBean(PostgresAgentStateStore.class);
            assertThat(ctx).doesNotHaveBean(PostgresSkillRepository.class);
            assertThat(ctx).hasSingleBean(OverlaySkillCatalog.class);

            OverlaySkillCatalog catalog = ctx.getBean(OverlaySkillCatalog.class);
            assertThat(catalog.runtime())
                    .as("runtime should be null when no DataSource")
                    .isNull();
        });
    }

    /**
     * workspace 不在版本管理内，每次装配都应把 classpath 内置的 AGENTS.md 覆盖落盘，
     * 保证随包升级的系统提示词始终生效（旧文件可能是上一版本残留）。
     */
    @Test
    void syncsWorkspaceAgentsMdOnEveryBoot() throws IOException {
        Path workspace = Files.createTempDirectory("vc-workspace-seed");
        HarnessAgentConfiguration config = new HarnessAgentConfiguration();

        config.syncWorkspaceAgentsMd(workspace);
        assertThat(workspace.resolve("AGENTS.md"))
                .as("boot must seed AGENTS.md from classpath")
                .isRegularFile()
                .content(StandardCharsets.UTF_8)
                .contains("VastCortex");

        // 显式指定 UTF-8：writeString 按 UTF-8 落盘，而 AssertJ content() 默认走平台编码，
        // 在 file.encoding=GBK 的构建机上会读回乱码导致断言失败
        Files.writeString(workspace.resolve("AGENTS.md"), "# 旧版本残留", StandardCharsets.UTF_8);
        config.syncWorkspaceAgentsMd(workspace);
        assertThat(workspace.resolve("AGENTS.md"))
                .as("existing AGENTS.md must be refreshed from classpath on every boot")
                .content(StandardCharsets.UTF_8)
                .contains("VastCortex");
    }

    /**
     * 只从 {@link HarnessAgentConfiguration} 中委托与 PG 直接相关的 bean 方法，
     * 不拉 {@code harnessAgent} 及其完整依赖链。
     * <p>
     * 所有 PG bean 均通过 {@code delegate} 调用生产代码，不复制 builder 链——
     * 这样生产方法中的表名、{@code createIfNotExist(false)} 等参数都会被测到。
     * H2 的 DDL 由 {@code h2-agentscope-init.sql}（INIT=RUNSCRIPT）提前建好，
     * 与生产的 {@code createIfNotExist(false)} 配合验证 Flyway DDL ↔ 框架探测契约。
     */
    @Configuration
    static class PgBeanSlice {

        private final HarnessAgentConfiguration delegate = new HarnessAgentConfiguration();
        private final AgentProperties properties = defaultProperties();

        @Bean
        AgentProperties agentProperties() {
            return properties;
        }

        @Bean
        ClasspathSkillRepository bundledSkillRepository() throws IOException {
            return delegate.bundledSkillRepository(properties);
        }

        @Bean
        PostgresSkillRepository postgresSkillRepository(
                ObjectProvider<DataSource> dsProvider) {
            return delegate.postgresSkillRepository(dsProvider, properties);
        }

        @Bean
        PostgresAgentStateStore postgresAgentStateStore(
                ObjectProvider<DataSource> dsProvider) {
            return delegate.postgresAgentStateStore(dsProvider, properties);
        }

        @Bean
        OverlaySkillCatalog overlaySkillCatalog(
                ClasspathSkillRepository bundled,
                ObjectProvider<PostgresSkillRepository> runtime) {
            return delegate.overlaySkillCatalog(bundled, runtime);
        }

        static AgentProperties defaultProperties() {
            AgentProperties p = new AgentProperties();
            p.setSchemaName("vast_cortex");
            p.setSessionTableName("vc_sessions");
            p.setSkillsTableName("vc_skills");
            p.setSkillResourcesTableName("vc_skill_resources");
            return p;
        }
    }

    /**
     * 无 DataSource 场景——不注册 {@code DataSourceInitializer}，验证 PG bean 正常缺席。
     */
    @Configuration
    static class PgBeanSliceNoDs {

        private final HarnessAgentConfiguration delegate = new HarnessAgentConfiguration();
        private final AgentProperties properties = PgBeanSlice.defaultProperties();

        @Bean
        AgentProperties agentProperties() {
            return properties;
        }

        @Bean
        ClasspathSkillRepository bundledSkillRepository() throws IOException {
            return delegate.bundledSkillRepository(properties);
        }

        @Bean
        OverlaySkillCatalog overlaySkillCatalog(
                ClasspathSkillRepository bundled,
                ObjectProvider<PostgresSkillRepository> runtime) {
            return delegate.overlaySkillCatalog(bundled, runtime);
        }
    }
}
