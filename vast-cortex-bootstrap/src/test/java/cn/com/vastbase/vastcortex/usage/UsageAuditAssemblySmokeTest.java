package cn.com.vastbase.vastcortex.usage;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.config.HarnessSharedRuntime;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeRegistry;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentKnowledgeValidator;
import cn.com.vastbase.vastcortex.agent.definition.service.impl.AgentDefinitionServiceImpl;
import cn.com.vastbase.vastcortex.agent.definition.turn.AgentPromptMiddleware;
import cn.com.vastbase.vastcortex.agent.mcp.AgentMcpBinder;
import cn.com.vastbase.vastcortex.agent.sandbox.runtime.AgentSandboxFilesystemFactory;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillToolGroupMiddleware;
import cn.com.vastbase.vastcortex.agent.toolscope.filter.ToolScopeMiddleware;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditSink;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditSupport;
import cn.com.vastbase.vastcortex.agent.usage.UsageAuditMiddleware;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.controller.UsageAuditAdminController;
import cn.com.vastbase.vastcortex.gateway.GatewayUsageRecorder;
import cn.com.vastbase.vastcortex.llm.agentscope.AgentScopeModelFactory;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.platform.usage.config.UsageProperties;
import cn.com.vastbase.vastcortex.platform.usage.service.AgentRunAuditService;
import cn.com.vastbase.vastcortex.platform.usage.service.GatewayUsageLogService;
import cn.com.vastbase.vastcortex.platform.usage.service.UsageAuditQueryService;
import cn.com.vastbase.vastcortex.platform.usage.service.impl.AgentRunAuditServiceImpl;
import cn.com.vastbase.vastcortex.platform.usage.service.impl.GatewayUsageLogServiceImpl;
import cn.com.vastbase.vastcortex.platform.usage.service.impl.UsageAuditQueryServiceImpl;
import cn.com.vastbase.vastcortex.platform.usage.service.impl.UsageAuditRetentionServiceImpl;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageAuditExecutors;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageAuditRetentionScheduler;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.state.InMemoryAgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.tools.ToolsConfig;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 用量审计 Bean 真实 Spring 装配冒烟：覆盖定义服务与 Harness 装配链，禁止循环依赖。
 */
class UsageAuditAssemblySmokeTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    DataSourceAutoConfiguration.class, MybatisPlusAutoConfiguration.class))
            .withUserConfiguration(UsageScan.class)
            .withPropertyValues(
                    "spring.main.allow-circular-references=false",
                    "spring.datasource.url=jdbc:h2:mem:usage_wiring;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                    "spring.datasource.driver-class-name=org.h2.Driver",
                    "spring.datasource.username=sa",
                    "spring.datasource.password=",
                    "mybatis-plus.global-config.db-config.schema=vast_cortex");

    @Test
    void usageAuditBeansAssemble() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(UsageAuditAdminController.class);
            assertThat(ctx).hasSingleBean(GatewayUsageLogService.class);
            assertThat(ctx).hasSingleBean(AgentRunAuditService.class);
            assertThat(ctx).hasSingleBean(UsageAuditQueryService.class);
            assertThat(ctx).hasSingleBean(UsageAuditExecutors.class);
            assertThat(ctx).hasSingleBean(GatewayUsageRecorder.class);
            assertThat(ctx).hasSingleBean(AgentRunAuditSink.class);
            assertThat(ctx).hasSingleBean(AgentRunAuditSupport.class);
            assertThat(ctx).hasSingleBean(UsageAuditMiddleware.class);
            assertThat(ctx).hasSingleBean(AgentDefinitionService.class);
            assertThat(ctx).hasSingleBean(AgentDefinitionServiceImpl.class);
            assertThat(ctx).hasSingleBean(AgentRuntimeRegistry.class);
            assertThat(ctx).hasSingleBean(HarnessSharedRuntime.class);
        });
    }

    @Configuration
    @MapperScan({
            "cn.com.vastbase.vastcortex.platform.usage.mapper",
            "cn.com.vastbase.vastcortex.agent.definition.mapper"
    })
    @Import({
            UsageProperties.class,
            UsageAuditExecutors.class,
            GatewayUsageLogServiceImpl.class,
            AgentRunAuditServiceImpl.class,
            UsageAuditQueryServiceImpl.class,
            UsageAuditRetentionServiceImpl.class,
            UsageAuditRetentionScheduler.class,
            UsageAuditAdminController.class,
            GatewayUsageRecorder.class,
            AgentRunAuditSinkImpl.class,
            AgentRunAuditSupport.class,
            UsageAuditMiddleware.class,
            AgentDefinitionServiceImpl.class,
            AgentRuntimeRegistry.class
    })
    static class UsageScan {

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        ApiKeyService apiKeyService() {
            return mock(ApiKeyService.class);
        }

        @Bean
        AgentProperties agentProperties() {
            return new AgentProperties();
        }

        @Bean
        ModelConfigService modelConfigService() {
            return mock(ModelConfigService.class);
        }

        @Bean
        OverlaySkillCatalog overlaySkillCatalog() {
            return mock(OverlaySkillCatalog.class);
        }

        @Bean
        RemoteMcpService remoteMcpService() {
            return mock(RemoteMcpService.class);
        }

        @Bean
        AgentMcpBinder agentMcpBinder() {
            return mock(AgentMcpBinder.class);
        }

        @Bean
        AgentKnowledgeValidator agentKnowledgeValidator() {
            return mock(AgentKnowledgeValidator.class);
        }

        @Bean
        AgentSandboxFilesystemFactory agentSandboxFilesystemFactory() {
            return mock(AgentSandboxFilesystemFactory.class);
        }

        @Bean
        HarnessSharedRuntime harnessSharedRuntime(UsageAuditMiddleware usageAuditMiddleware)
                throws Exception {
            return new HarnessSharedRuntime(
                    mock(AgentScopeModelFactory.class),
                    () -> 0,
                    new Toolkit(),
                    new ToolsConfig(),
                    Files.createTempDirectory("usage-audit-harness-"),
                    mock(OverlaySkillCatalog.class),
                    new InMemoryAgentStateStore(),
                    mock(AgentPromptMiddleware.class),
                    mock(ToolScopeMiddleware.class),
                    mock(SkillToolGroupMiddleware.class),
                    null,
                    usageAuditMiddleware);
        }
    }
}
