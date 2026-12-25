package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.agent.definition.turn.AgentSnapshotContextApplier;
import cn.com.vastbase.vastcortex.agent.mcp.AgentMcpBinder;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.harness.agent.HarnessAgent;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;

/**
 * 控制台与对外协议共用的编排运行准备：启用校验 → 装配上下文 → MCP → 取壳。
 */
@Component
public class OrchestratedRunPreparer {

    private final AgentDefinitionService definitionService;
    private final RuntimeContextAssembler assembler;
    private final AgentSnapshotContextApplier snapshotContextApplier;
    private final AgentMcpBinder agentMcpBinder;
    private final AgentRuntimeRegistry agentRuntimeRegistry;
    private final ChatGateway chatGateway;
    private final AgentProperties agentProperties;

    public OrchestratedRunPreparer(
            AgentDefinitionService definitionService,
            RuntimeContextAssembler assembler,
            AgentSnapshotContextApplier snapshotContextApplier,
            AgentMcpBinder agentMcpBinder,
            AgentRuntimeRegistry agentRuntimeRegistry,
            ChatGateway chatGateway) {
        this(
                definitionService,
                assembler,
                snapshotContextApplier,
                agentMcpBinder,
                agentRuntimeRegistry,
                chatGateway,
                new AgentProperties());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OrchestratedRunPreparer(
            AgentDefinitionService definitionService,
            RuntimeContextAssembler assembler,
            AgentSnapshotContextApplier snapshotContextApplier,
            AgentMcpBinder agentMcpBinder,
            AgentRuntimeRegistry agentRuntimeRegistry,
            ChatGateway chatGateway,
            AgentProperties agentProperties) {
        this.definitionService = definitionService;
        this.assembler = assembler;
        this.snapshotContextApplier = snapshotContextApplier;
        this.agentMcpBinder = agentMcpBinder;
        this.agentRuntimeRegistry = agentRuntimeRegistry;
        this.chatGateway = chatGateway;
        this.agentProperties = agentProperties;
    }

    /**
     * @param snapshot 已冻结快照（首轮由调用方 freeze，续聊取会话行）
     * @param surface  {@link AgentRuntimeSurface#CONSOLE} 或 {@link AgentRuntimeSurface#PUBLIC}
     */
    public PreparedRun prepare(
            String tenantId,
            String userId,
            String sessionId,
            Map<String, String> knowledgeHeaders,
            String agentId,
            AgentDefinitionConfig snapshot,
            AgentRuntimeSurface surface) {
        Objects.requireNonNull(snapshot, "snapshot");
        AgentRuntimeSurface resolvedSurface = AgentRuntimeSurface.orConsole(surface);
        definitionService.requireEnabled(agentId);
        ChatModelSelection selection = new ChatModelSelection(snapshot.modelId());
        ensureSelectionAvailable(selection);
        RuntimeContext base = assembler.assemble(
                tenantId, userId, sessionId, knowledgeHeaders, selection);
        RuntimeContext runtimeContext = snapshotContextApplier.apply(base, snapshot, tenantId);
        SkillFilter skillFilter = runtimeContext.get(SkillFilter.class);
        if (skillFilter == null) {
            skillFilter = SkillFilter.none();
        }
        agentMcpBinder.ensure(snapshot.mcps());
        AgentHarnessSpec harnessSpec = AgentHarnessSpec.from(
                snapshot, agentProperties.getSandbox().resolvedDefaultImage());
        HarnessAgent shell = agentRuntimeRegistry.get(agentId, resolvedSurface, harnessSpec);
        agentMcpBinder.syncShell(shell.getToolkit());
        return new PreparedRun(shell, runtimeContext, skillFilter, snapshot);
    }

    private void ensureSelectionAvailable(ChatModelSelection selection) {
        ChatModelSelection safe = selection == null ? ChatModelSelection.SYSTEM_DEFAULT : selection;
        if (safe.isSystemDefault()) {
            if (!chatGateway.isEnabled()) {
                throw new VastCortexLLMUnavailableException();
            }
            return;
        }
        chatGateway.runtimeFor(safe);
    }
}
