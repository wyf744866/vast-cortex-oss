package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolAssembly;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentCompactionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentToolResultEvictionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentHarnessSpec;
import cn.com.vastbase.vastcortex.agent.sandbox.runtime.AgentSandboxFilesystemFactory;
import cn.com.vastbase.vastcortex.agent.definition.turn.AgentPromptMiddleware;
import cn.com.vastbase.vastcortex.agent.toolscope.filter.ToolScopeMiddleware;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillToolGroupMiddleware;
import cn.com.vastbase.vastcortex.agent.usage.UsageAuditMiddleware;
import cn.com.vastbase.vastcortex.llm.agentscope.AgentScopeModelFactory;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.IsolationScope;
import io.agentscope.harness.agent.filesystem.spec.LocalFilesystemSpec;
import io.agentscope.harness.agent.sandbox.impl.docker.DockerFilesystemSpec;
import io.agentscope.harness.agent.memory.compaction.CompactionConfig;
import io.agentscope.harness.agent.memory.compaction.ToolResultEvictionConfig;
import io.agentscope.harness.agent.tools.ToolsConfig;
import io.agentscope.harness.agent.workspace.LocalFsMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;
import java.util.function.IntSupplier;

/**
 * 测一测单例与编排 Registry 共用的 Harness 底座；按 name/sysPrompt/workspace 创建互不共享的 {@link HarnessAgent} 壳。
 * <p>
 * Toolkit / SkillRepo / Model / StateStore / middleware 共享，须线程安全；用户态只进 RuntimeContext。
 * 测一测与编排工作区同级：{@link #probeWorkspace()} 与 {@link #orchestratedWorkspace(String)}
 * 都在 {@code {workspaceRoot}/agents/{id}} 下，互不为父子。
 */
public final class HarnessSharedRuntime {

    private static final Logger log = LoggerFactory.getLogger(HarnessSharedRuntime.class);
    private static final String CLASSPATH_AGENTS_MD = "AGENTS.md";

    private final AgentScopeModelFactory modelFactory;
    private final IntSupplier sessionMaxTokens;
    private final Toolkit toolkit;
    private final ToolsConfig toolsConfig;
    private final Path workspaceRoot;
    private final OverlaySkillCatalog catalog;
    private final AgentStateStore stateStore;
    private final AgentPromptMiddleware agentPromptMiddleware;
    private final ToolScopeMiddleware agentToolScopeMiddleware;
    private final SkillToolGroupMiddleware knowledgeSkillToolGroupMiddleware;
    private final AgentSandboxFilesystemFactory sandboxFilesystemFactory;
    private final UsageAuditMiddleware usageAuditMiddleware;

    public HarnessSharedRuntime(
            AgentScopeModelFactory modelFactory,
            IntSupplier sessionMaxTokens,
            Toolkit toolkit,
            ToolsConfig toolsConfig,
            Path workspaceRoot,
            OverlaySkillCatalog catalog,
            AgentStateStore stateStore,
            AgentPromptMiddleware agentPromptMiddleware,
            ToolScopeMiddleware agentToolScopeMiddleware,
            SkillToolGroupMiddleware knowledgeSkillToolGroupMiddleware) {
        this(
                modelFactory,
                sessionMaxTokens,
                toolkit,
                toolsConfig,
                workspaceRoot,
                catalog,
                stateStore,
                agentPromptMiddleware,
                agentToolScopeMiddleware,
                knowledgeSkillToolGroupMiddleware,
                null,
                null);
    }

    public HarnessSharedRuntime(
            AgentScopeModelFactory modelFactory,
            IntSupplier sessionMaxTokens,
            Toolkit toolkit,
            ToolsConfig toolsConfig,
            Path workspaceRoot,
            OverlaySkillCatalog catalog,
            AgentStateStore stateStore,
            AgentPromptMiddleware agentPromptMiddleware,
            ToolScopeMiddleware agentToolScopeMiddleware,
            SkillToolGroupMiddleware knowledgeSkillToolGroupMiddleware,
            AgentSandboxFilesystemFactory sandboxFilesystemFactory) {
        this(
                modelFactory,
                sessionMaxTokens,
                toolkit,
                toolsConfig,
                workspaceRoot,
                catalog,
                stateStore,
                agentPromptMiddleware,
                agentToolScopeMiddleware,
                knowledgeSkillToolGroupMiddleware,
                sandboxFilesystemFactory,
                null);
    }

    public HarnessSharedRuntime(
            AgentScopeModelFactory modelFactory,
            IntSupplier sessionMaxTokens,
            Toolkit toolkit,
            ToolsConfig toolsConfig,
            Path workspaceRoot,
            OverlaySkillCatalog catalog,
            AgentStateStore stateStore,
            AgentPromptMiddleware agentPromptMiddleware,
            ToolScopeMiddleware agentToolScopeMiddleware,
            SkillToolGroupMiddleware knowledgeSkillToolGroupMiddleware,
            AgentSandboxFilesystemFactory sandboxFilesystemFactory,
            UsageAuditMiddleware usageAuditMiddleware) {
        this.modelFactory = Objects.requireNonNull(modelFactory, "modelFactory");
        this.sessionMaxTokens = Objects.requireNonNull(sessionMaxTokens, "sessionMaxTokens");
        this.toolkit = Objects.requireNonNull(toolkit, "toolkit");
        this.toolsConfig = Objects.requireNonNull(toolsConfig, "toolsConfig");
        this.workspaceRoot = Objects.requireNonNull(workspaceRoot, "workspaceRoot");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore");
        this.agentPromptMiddleware = Objects.requireNonNull(agentPromptMiddleware, "agentPromptMiddleware");
        this.agentToolScopeMiddleware =
                Objects.requireNonNull(agentToolScopeMiddleware, "agentToolScopeMiddleware");
        this.knowledgeSkillToolGroupMiddleware = Objects.requireNonNull(
                knowledgeSkillToolGroupMiddleware, "knowledgeSkillToolGroupMiddleware");
        this.sandboxFilesystemFactory = sandboxFilesystemFactory;
        this.usageAuditMiddleware = usageAuditMiddleware;
    }

    public Toolkit toolkit() {
        return toolkit;
    }

    public AgentStateStore stateStore() {
        return stateStore;
    }

    /** 站点 workspace 根。测一测与编排的工作区都是它下面的 {@code agents/{id}}，根目录本身不是任何壳的工作区。 */
    public Path workspaceRoot() {
        return workspaceRoot;
    }

    /**
     * 测一测工作区：{@code {workspaceRoot}/agents/vast-cortex}，与编排定义同级。
     */
    public Path probeWorkspace() {
        return agentWorkspace(AgentDefinitionConstants.PROBE_AGENT_ID);
    }

    /**
     * 编排 Agent 专属工作区：{@code {workspaceRoot}/agents/{agentId}}。
     * {@code agentId} 须已规范化（仅小写字母、数字、连字符），且不得是测一测保留 id。
     */
    public Path orchestratedWorkspace(String agentId) {
        if (AgentDefinitionConstants.PROBE_AGENT_ID.equals(agentId)) {
            throw new IllegalArgumentException(
                    "agentId is reserved: " + AgentDefinitionConstants.PROBE_AGENT_ID);
        }
        return agentWorkspace(agentId);
    }

    /**
     * 测一测：使用与编排同级的专属工作区，内置工具只听 {@code tools.json}。
     * 无 shell：{@link HarnessAgent.Builder#disableShellTool()} 同时关掉工具注册与
     * {@code ShellPathPolicy.noShell()}，避免提示词仍露出 files-root / Code Execution。
     */
    public HarnessAgent create(String name, String sysPrompt) {
        Path workspace = probeWorkspace();
        HarnessAgent agent = build(name, sysPrompt, workspace, true, false);
        BuiltinToolAssembly.assertDeniedToolsAbsent(agent.getToolkit(), toolsConfig.getDeny());
        log.info(
                "created probe HarnessAgent name={} workspace={} hostTools={}",
                agent.getName(),
                workspace.toAbsolutePath(),
                toolkit.getToolNames());
        return agent;
    }

    /**
     * 编排定义：不套 {@code tools.json}，壳上的内置工具只留 {@code builtins}；
     * {@code shellEnabled} 决定是否注册 shell（与提示词路径策略一致）。
     * 默认控制台表面（USER 隔离）与 {@link AgentRuntimeConfig#defaults()}。
     */
    public HarnessAgent createOrchestrated(
            String name,
            String sysPrompt,
            Path workspace,
            List<String> builtins,
            boolean shellEnabled) {
        return createOrchestrated(
                name, sysPrompt, workspace, builtins, shellEnabled, AgentRuntimeSurface.CONSOLE);
    }

    /**
     * 编排定义建壳；{@link AgentRuntimeSurface#PUBLIC} 使用会话级文件隔离。
     * 兼容旧调用：runtime 取现网默认。
     */
    public HarnessAgent createOrchestrated(
            String name,
            String sysPrompt,
            Path workspace,
            List<String> builtins,
            boolean shellEnabled,
            AgentRuntimeSurface surface) {
        return createOrchestrated(
                name, sysPrompt, workspace, builtins, shellEnabled, surface, AgentRuntimeConfig.defaults());
    }

    /**
     * 编排定义建壳；按 {@link AgentHarnessSpec} 装配 builtins / shell / runtime。
     */
    public HarnessAgent createOrchestrated(
            String name,
            String sysPrompt,
            Path workspace,
            AgentHarnessSpec harnessSpec,
            AgentRuntimeSurface surface) {
        Objects.requireNonNull(harnessSpec, "harnessSpec");
        return createOrchestrated(
                name,
                sysPrompt,
                workspace,
                harnessSpec.builtins(),
                harnessSpec.shell(),
                surface,
                harnessSpec.runtime(),
                harnessSpec);
    }

    /**
     * 编排定义建壳；按 {@code runtime} 装配 maxIters / maxRetries / 压缩 / 工具结果落盘。
     */
    public HarnessAgent createOrchestrated(
            String name,
            String sysPrompt,
            Path workspace,
            List<String> builtins,
            boolean shellEnabled,
            AgentRuntimeSurface surface,
            AgentRuntimeConfig runtime) {
        return createOrchestrated(
                name, sysPrompt, workspace, builtins, shellEnabled, surface, runtime, null);
    }

    private HarnessAgent createOrchestrated(
            String name,
            String sysPrompt,
            Path workspace,
            List<String> builtins,
            boolean shellEnabled,
            AgentRuntimeSurface surface,
            AgentRuntimeConfig runtime,
            AgentHarnessSpec harnessSpec) {
        AgentRuntimeSurface resolved = resolveOrchestratedSurface(surface);
        AgentRuntimeConfig runtimeConfig = resolveOrchestratedRuntime(runtime);
        HarnessAgent agent = build(
                name,
                sysPrompt,
                workspace,
                false,
                shellEnabled,
                resolved,
                runtimeConfig,
                harnessSpec);
        BuiltinToolAssembly.retainSelected(agent.getToolkit(), builtins);
        log.info(
                "created orchestrated HarnessAgent name={} workspace={} builtins={} "
                        + "shell={} surface={} maxIters={} modelRetryCount={}",
                agent.getName(),
                workspace.toAbsolutePath(),
                builtins,
                shellEnabled,
                resolved,
                runtimeConfig.maxIters(),
                runtimeConfig.modelRetryCount());
        return agent;
    }

    private HarnessAgent build(
            String name,
            String sysPrompt,
            Path workspace,
            boolean probe,
            boolean shellEnabled) {
        return build(
                name,
                sysPrompt,
                workspace,
                probe,
                shellEnabled,
                AgentRuntimeSurface.CONSOLE,
                null,
                null);
    }

    private HarnessAgent build(
            String name,
            String sysPrompt,
            Path workspace,
            boolean probe,
            boolean shellEnabled,
            AgentRuntimeSurface surface,
            AgentRuntimeConfig runtime,
            AgentHarnessSpec harnessSpec) {
        Path resolvedWorkspace = Objects.requireNonNull(workspace, "workspace");
        prepareWorkspace(resolvedWorkspace);
        String resolvedName = name == null || name.isBlank()
                ? AgentDefinitionConstants.PROBE_AGENT_ID
                : name.trim();
        String resolvedPrompt = sysPrompt == null || sysPrompt.isBlank()
                ? AgentDefinitionConstants.DEFAULT_SYS_PROMPT
                : sysPrompt;
        HarnessAgent.Builder builder = HarnessAgent.builder()
                .name(resolvedName)
                .sysPrompt(resolvedPrompt)
                .model(modelFactory.hotSwapModel(sessionMaxTokens))
                .toolkit(toolkit)
                .workspace(resolvedWorkspace)
                .enableSkillManageTool(false)
                .middleware(agentPromptMiddleware)
                .middleware(agentToolScopeMiddleware)
                .middleware(knowledgeSkillToolGroupMiddleware);
        if (usageAuditMiddleware != null) {
            builder.middleware(usageAuditMiddleware);
        }
        builder.skillRepository(catalog.bundled()).stateStore(stateStore);
        applyFilesystem(builder, probe, surface, harnessSpec);
        // tools.json 与 runtime 限额正交：probe 套 tools.json；runtime 非 null 才装配限额。
        if (probe) {
            builder.toolsConfig(toolsConfig);
        } else {
            builder.disableToolsConfig();
        }
        if (runtime != null) {
            applyOrchestratedRuntime(builder, runtime);
        }
        // ToolFilter 在 shellPolicy 固化之后才跑；
        // 无 shell 必须 disableShellTool，否则提示词会撒谎。
        if (!shellEnabled) {
            builder.disableShellTool();
        }
        if (catalog.runtime() != null) {
            builder.skillRepository(catalog.runtime());
        }
        return builder.build();
    }

    /**
     * 探测壳永不装配 Docker。编排壳按快照 {@code sandbox.mode} 选择本地或 Docker 文件系统；
     * {@code PUBLIC} 一律 SESSION。DOCKER 失败时抛错，不回落本地。
     */
    private void applyFilesystem(
            HarnessAgent.Builder builder,
            boolean probe,
            AgentRuntimeSurface surface,
            AgentHarnessSpec harnessSpec) {
        if (probe) {
            return;
        }
        boolean docker = harnessSpec != null && harnessSpec.dockerSandbox();
        if (docker) {
            if (sandboxFilesystemFactory == null) {
                throw new IllegalStateException("sandbox filesystem factory is required for DOCKER mode");
            }
            DockerFilesystemSpec dockerSpec =
                    sandboxFilesystemFactory.createDockerSpec(harnessSpec, surface);
            builder.filesystem(dockerSpec);
            return;
        }
        boolean sessionIsolation = surface == AgentRuntimeSurface.PUBLIC
                || (harnessSpec != null
                        && AgentSandboxConfig.ISOLATION_SESSION.equals(
                                harnessSpec.sandboxIsolationScope()));
        if (surface == AgentRuntimeSurface.PUBLIC) {
            builder.filesystem(new LocalFilesystemSpec()
                    .mode(LocalFsMode.ROOTED)
                    .isolationScope(IsolationScope.SESSION));
            return;
        }
        if (sessionIsolation) {
            builder.filesystem(new LocalFilesystemSpec()
                    .isolationScope(IsolationScope.SESSION));
        }
    }

    private static AgentRuntimeSurface resolveOrchestratedSurface(AgentRuntimeSurface surface) {
        return AgentRuntimeSurface.orConsole(surface);
    }

    private static AgentRuntimeConfig resolveOrchestratedRuntime(AgentRuntimeConfig runtime) {
        return runtime == null ? AgentRuntimeConfig.defaults() : runtime;
    }

    /** 按 {@link AgentRuntimeConfig} 固化步数、重试、压缩与工具结果落盘。 */
    private static void applyOrchestratedRuntime(
            HarnessAgent.Builder builder, AgentRuntimeConfig runtime) {
        Objects.requireNonNull(runtime, "runtime");
        builder.maxIters(runtime.maxIters());
        builder.maxRetries(runtime.modelMaxAttempts());
        AgentCompactionConfig compaction = runtime.compaction();
        if (compaction.enabled()) {
            builder.compaction(CompactionConfig.builder()
                    .triggerTokens(compaction.triggerTokens())
                    .triggerMessages(compaction.triggerMessages())
                    .keepTokens(0)
                    .keepMessages(compaction.keepMessages())
                    .build());
        } else {
            builder.disableCompaction();
        }
        AgentToolResultEvictionConfig eviction = runtime.toolResultEviction();
        if (eviction.enabled()) {
            builder.toolResultEviction(ToolResultEvictionConfig.builder()
                    .maxResultChars(eviction.maxResultChars())
                    .build());
        } else {
            builder.disableToolResultEviction();
        }
    }

    private Path agentWorkspace(String agentId) {
        Objects.requireNonNull(agentId, "agentId");
        if (agentId.isBlank()) {
            throw new IllegalArgumentException("agentId is blank");
        }
        return workspaceRoot
                .resolve(AgentDefinitionConstants.WORKSPACE_AGENTS_DIR)
                .resolve(agentId);
    }

    private void prepareWorkspace(Path workspace) {
        try {
            Files.createDirectories(workspace);
            syncWorkspaceAgentsMd(workspace);
        } catch (IOException e) {
            throw new IllegalStateException("failed to prepare workspace: " + workspace, e);
        }
    }

    private void syncWorkspaceAgentsMd(Path workspace) throws IOException {
        Path target = workspace.resolve(CLASSPATH_AGENTS_MD);
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(CLASSPATH_AGENTS_MD)) {
            if (in == null) {
                throw new IllegalStateException("classpath:" + CLASSPATH_AGENTS_MD + " is required");
            }
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
