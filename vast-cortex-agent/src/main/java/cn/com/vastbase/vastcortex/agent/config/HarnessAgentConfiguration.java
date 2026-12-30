package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.turn.AgentPromptMiddleware;
import cn.com.vastbase.vastcortex.agent.toolscope.filter.ToolScopeMiddleware;
import cn.com.vastbase.vastcortex.agent.skill.assemble.SkillToolGroupAssembler;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillToolGroupMiddleware;
import cn.com.vastbase.vastcortex.agent.usage.UsageAuditMiddleware;
import cn.com.vastbase.vastcortex.agent.toolscope.sync.CorpusToolkitSync;
import cn.com.vastbase.vastcortex.agent.toolscope.sync.RemoteKnowledgeToolkitSync;
import cn.com.vastbase.vastcortex.llm.agentscope.AgentScopeModelFactory;
import cn.com.vastbase.vastcortex.agent.sandbox.runtime.AgentSandboxFilesystemFactory;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.skill.repository.ClasspathSkillRepository;
import io.agentscope.core.skill.repository.postgresql.PostgresSkillRepository;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.state.InMemoryAgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.extensions.postgresql.state.PostgresAgentStateStore;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.tools.ToolsConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

/**
 * 手工装配 Harness 底座与测一测单例，不使用 AgentScope Spring Boot starter。
 * <p>
 * 库表统一由 Flyway 建立后框架侧关闭自动建表，故本类依赖 PG 表的 Bean
 * （{@code postgresSkillRepository} 等）必须晚于 Flyway 初始化，由
 * {@link DependsOnDatabaseInitialization} 保证（否则新库首启时表尚不存在）。
 */
@Configuration
@EnableConfigurationProperties(AgentProperties.class)
@DependsOnDatabaseInitialization
public class HarnessAgentConfiguration {

    private static final Logger log = LoggerFactory.getLogger(HarnessAgentConfiguration.class);
    private static final String WORKSPACE_TOOLS_JSON = "tools.json";
    private static final String CLASSPATH_AGENTS_MD = "AGENTS.md";

    @Bean
    public ClasspathSkillRepository bundledSkillRepository(AgentProperties properties) throws IOException {
        ClasspathSkillRepository repo = new ClasspathSkillRepository(properties.getClasspathSkillsRoot());
        repo.setWriteable(false);
        return repo;
    }

    @Bean
    public PostgresSkillRepository postgresSkillRepository(
            ObjectProvider<DataSource> dataSourceProvider, AgentProperties properties) {
        DataSource ds = dataSourceProvider.getIfAvailable();
        if (ds == null) {
            log.info("No DataSource available — PostgresSkillRepository will not be created");
            return null;
        }
        return PostgresSkillRepository.builder(ds)
                .schemaName(properties.getSchemaName())
                .skillsTableName(properties.getSkillsTableName())
                .resourcesTableName(properties.getSkillResourcesTableName())
                .createIfNotExist(false)
                .writeable(true)
                .build();
    }

    @Bean
    public PostgresAgentStateStore postgresAgentStateStore(
            ObjectProvider<DataSource> dataSourceProvider, AgentProperties properties) {
        DataSource ds = dataSourceProvider.getIfAvailable();
        if (ds == null) {
            log.info("No DataSource available — PostgresAgentStateStore will not be created");
            return null;
        }
        return PostgresAgentStateStore.builder(ds)
                .schemaName(properties.getSchemaName())
                .tableName(properties.getSessionTableName())
                .createIfNotExist(false)
                .build();
    }

    @Bean
    public OverlaySkillCatalog overlaySkillCatalog(
            ClasspathSkillRepository bundled,
            ObjectProvider<PostgresSkillRepository> runtime) {
        return new OverlaySkillCatalog(bundled, runtime.getIfAvailable());
    }

    /**
     * 测一测与编排 Registry 共享的 Harness 底座（Toolkit / middleware / store 等）。
     */
    @Bean
    public HarnessSharedRuntime harnessSharedRuntime(
            AgentScopeModelFactory modelFactory,
            CorpusToolkitSync corpusToolkitSync,
            RemoteKnowledgeToolkitSync remoteKnowledgeToolkitSync,
            SkillToolGroupAssembler skillToolGroupAssembler,
            SkillToolGroupMiddleware skillToolGroupMiddleware,
            AgentPromptMiddleware agentPromptMiddleware,
            ToolScopeMiddleware agentToolScopeMiddleware,
            ToolsJsonSupport toolsJsonSupport,
            CorpusRegistry corpusRegistry,
            AgentProperties properties,
            OverlaySkillCatalog catalog,
            ObjectProvider<PostgresAgentStateStore> postgresAgentStateStore,
            AgentSandboxFilesystemFactory sandboxFilesystemFactory,
            UsageAuditMiddleware usageAuditMiddleware) throws IOException {
        Files.createDirectories(properties.workspacePath());
        syncWorkspaceAgentsMd(properties.workspacePath());
        rejectWorkspaceMcpServers(properties.workspacePath(), toolsJsonSupport);
        ToolsConfig toolsConfig = toolsJsonSupport.loadAndValidate();
        Toolkit toolkit = new Toolkit();
        // 先语料 search_* 与远程检索工具，再按 Skill 元数据装组（convert_ddl / verify_ddl 经 SkillBound 进组，不裸挂）
        corpusToolkitSync.syncAll(toolkit);
        remoteKnowledgeToolkitSync.sync(toolkit);
        skillToolGroupAssembler.rebuild(toolkit);
        toolsConfig = toolsJsonSupport.mergeCorpusSearchTools(toolsConfig, corpusRegistry);
        toolsJsonSupport.validateBundledSkillRequiredToolsInAllow(toolsConfig, catalog.bundled());

        PostgresAgentStateStore pgStore = postgresAgentStateStore.getIfAvailable();
        AgentStateStore stateStore = Objects.requireNonNullElseGet(pgStore, InMemoryAgentStateStore::new);
        return new HarnessSharedRuntime(
                modelFactory,
                () -> properties.getChat().getMaxTokens(),
                toolkit,
                toolsConfig,
                properties.workspacePath(),
                catalog,
                stateStore,
                agentPromptMiddleware,
                agentToolScopeMiddleware,
                skillToolGroupMiddleware,
                sandboxFilesystemFactory,
                usageAuditMiddleware);
    }

    /**
     * 测一测 / 场景路径专用单例；编排定义走 {@code AgentRuntimeRegistry}，不复用本 Bean 作定义壳。
     */
    @Bean(destroyMethod = "close")
    public HarnessAgent harnessAgent(HarnessSharedRuntime sharedRuntime) {
        HarnessAgent agent = sharedRuntime.create(
                AgentDefinitionConstants.PROBE_AGENT_ID, AgentDefinitionConstants.DEFAULT_SYS_PROMPT);
        log.info("probe HarnessAgent singleton ready; host toolkit tools: {}",
                sharedRuntime.toolkit().getToolNames());
        log.info("audit: probe shell has write builtins denied and shell disabled");
        return agent;
    }

    /**
     * 每次启动将 classpath 内置的 {@code AGENTS.md} 覆盖落盘到 workspace。
     * workspace 不在版本管理内，覆盖式同步保证随包升级的系统提示词始终生效。
     */
    void syncWorkspaceAgentsMd(Path workspace) throws IOException {
        Path target = workspace.resolve(CLASSPATH_AGENTS_MD);
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(CLASSPATH_AGENTS_MD)) {
            if (in == null) {
                throw new IllegalStateException("classpath:" + CLASSPATH_AGENTS_MD + " is required");
            }
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            log.info("synced workspace AGENTS.md from classpath: {}", target.toAbsolutePath());
        }
    }

    private void rejectWorkspaceMcpServers(Path workspace, ToolsJsonSupport toolsJsonSupport) {
        Path workspaceTools = workspace.resolve(WORKSPACE_TOOLS_JSON);
        if (!Files.isRegularFile(workspaceTools)) {
            return;
        }
        toolsJsonSupport.validateFile(workspaceTools);
    }
}
