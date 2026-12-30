package cn.com.vastbase.vastcortex.agent.session;

import cn.com.vastbase.vastcortex.agent.access.agui.AguiTurnRunner;
import cn.com.vastbase.vastcortex.agent.access.agui.AguiTurnRunner.AguiTurnOpenRequest;
import cn.com.vastbase.vastcortex.agent.access.agui.AguiTurnRunner.AguiTurnResult;
import cn.com.vastbase.vastcortex.agent.access.agui.AguiTurnRunner.UserOrResume;
import cn.com.vastbase.vastcortex.agent.context.AgentMcpScope;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.definition.runtime.OrchestratedRunPreparer;
import cn.com.vastbase.vastcortex.agent.definition.runtime.PreparedRun;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionSnapshotService;
import cn.com.vastbase.vastcortex.agent.toolscope.activate.KnowledgeGroupActivator;
import cn.com.vastbase.vastcortex.agent.mcp.AgentMcpBinder;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionAgentBinding;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionModelBinding;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import cn.com.vastbase.vastcortex.agent.session.scenario.ScenarioSkillResolver;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillAutoLoader;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditContext;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditSupport;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.agui.model.AguiMessage;
import io.agentscope.core.agui.model.AguiResume;
import io.agentscope.core.agui.model.RunAgentInput;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.harness.agent.HarnessAgent;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 控制台会话业务：测一测 / 编排 Agent 分叉、快照锁定、AG-UI 开流与落库准备。
 * <p>
 * HTTP / SSE 桥接留在 Controller；开流骨架见 {@link AguiTurnRunner}。
 */
@Service
public class AgentSessionService {

    private static final String SESSION_MODEL_NOT_ELIGIBLE = "该模型不可作为会话模型";
    private static final String AGENT_SESSION_SNAPSHOT_MISSING = "agent session snapshot is missing";
    private static final String MISSING_RUN_ID = "runId is required";
    private static final String LEGACY_CONFIRM_RESULTS =
            "confirmResults is no longer supported; use resume[]";
    private static final String CANNOT_BIND_EXISTING_UNBOUND =
            "cannot bind agent_id to an existing unbound session";
    private static final String AGENT_SCENARIO_MUTUALLY_EXCLUSIVE =
            "agent_id and scenarioId are mutually exclusive";
    private static final String MODEL_ID_NOT_ALLOWED_WITH_AGENT =
            "modelId is not allowed when agent_id is set";
    private static final String MODEL_ID_NOT_ALLOWED_ON_BOUND =
            "modelId is not allowed on agent-bound session";
    private static final String SCENARIO_ID_NOT_ALLOWED_ON_BOUND =
            "scenarioId is not allowed on agent-bound session";
    private static final String AGENT_ID_CANNOT_CHANGE =
            "agent_id cannot be changed for existing session";
    private static final String USER_MESSAGE_ID_PREFIX = "msg-";

    private final HarnessAgent probeHarnessAgent;
    private final RuntimeContextAssembler assembler;
    private final ChatGateway chatGateway;
    private final ScenarioSkillResolver scenarioSkillResolver;
    private final SkillAutoLoader skillAutoLoader;
    private final AgentSessionHistoryService historyService;
    private final ModelConfigService modelConfigService;
    private final AgentDefinitionService definitionService;
    private final AgentDefinitionSnapshotService snapshotService;
    private final OrchestratedRunPreparer orchestratedRunPreparer;
    private final KnowledgeGroupActivator knowledgeActivator;
    private final AgentMcpBinder agentMcpBinder;
    private final RemoteMcpService remoteMcpService;
    private final AguiTurnRunner aguiTurnRunner;
    private final AgentRunAuditSupport auditSupport;

    public AgentSessionService(
            HarnessAgent harnessAgent,
            RuntimeContextAssembler assembler,
            ChatGateway chatGateway,
            ScenarioSkillResolver scenarioSkillResolver,
            SkillAutoLoader skillAutoLoader,
            AgentSessionHistoryService historyService,
            ModelConfigService modelConfigService,
            AgentDefinitionService definitionService,
            AgentDefinitionSnapshotService snapshotService,
            OrchestratedRunPreparer orchestratedRunPreparer,
            KnowledgeGroupActivator knowledgeActivator,
            AgentMcpBinder agentMcpBinder,
            RemoteMcpService remoteMcpService,
            AguiTurnRunner aguiTurnRunner) {
        this(
                harnessAgent,
                assembler,
                chatGateway,
                scenarioSkillResolver,
                skillAutoLoader,
                historyService,
                modelConfigService,
                definitionService,
                snapshotService,
                orchestratedRunPreparer,
                knowledgeActivator,
                agentMcpBinder,
                remoteMcpService,
                aguiTurnRunner,
                null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AgentSessionService(
            HarnessAgent harnessAgent,
            RuntimeContextAssembler assembler,
            ChatGateway chatGateway,
            ScenarioSkillResolver scenarioSkillResolver,
            SkillAutoLoader skillAutoLoader,
            AgentSessionHistoryService historyService,
            ModelConfigService modelConfigService,
            AgentDefinitionService definitionService,
            AgentDefinitionSnapshotService snapshotService,
            OrchestratedRunPreparer orchestratedRunPreparer,
            KnowledgeGroupActivator knowledgeActivator,
            AgentMcpBinder agentMcpBinder,
            RemoteMcpService remoteMcpService,
            AguiTurnRunner aguiTurnRunner,
            AgentRunAuditSupport auditSupport) {
        this.probeHarnessAgent = harnessAgent;
        this.assembler = assembler;
        this.chatGateway = chatGateway;
        this.scenarioSkillResolver = scenarioSkillResolver;
        this.skillAutoLoader =
                Objects.requireNonNull(skillAutoLoader, "skillAutoLoader");
        this.historyService = historyService;
        this.modelConfigService = modelConfigService;
        this.definitionService = definitionService;
        this.snapshotService = snapshotService;
        this.orchestratedRunPreparer = orchestratedRunPreparer;
        this.knowledgeActivator = Objects.requireNonNull(knowledgeActivator, "knowledgeActivator");
        this.agentMcpBinder = agentMcpBinder;
        this.remoteMcpService = remoteMcpService;
        this.aguiTurnRunner = Objects.requireNonNull(aguiTurnRunner, "aguiTurnRunner");
        this.auditSupport = auditSupport;
    }

    /**
     * 开启一轮对话：校验绑定规则，装配上下文，落库 user（resume 跳过），返回 AG-UI 事件流。
     */
    public AgentSessionTurnOutcome openTurn(AgentSessionTurnRequest request) {
        Objects.requireNonNull(request, "request");
        String tenantId = request.tenantId();
        String userId = request.userId();
        String sessionId = request.sessionId();
        String runId = requireNonBlank(request.runId(), MISSING_RUN_ID);
        try {
            return openTurnInternal(request, tenantId, userId, sessionId, runId);
        } catch (RuntimeException e) {
            recordConsoleFailure(runId, sessionId, userId, request.agentId(), e);
            throw e;
        }
    }

    private AgentSessionTurnOutcome openTurnInternal(
            AgentSessionTurnRequest request,
            String tenantId,
            String userId,
            String sessionId,
            String runId) {
        String requestAgentId = normalizeId(request.agentId());
        String requestScenarioId = normalizeId(request.scenarioId());
        String requestModelId = normalizeId(request.modelId());

        RunAgentInput input = toRunAgentInput(sessionId, runId, request);
        UserOrResume userOrResume = aguiTurnRunner.requireUserOrResume(input);
        boolean hasResume = userOrResume.hasResume();
        String userText = userOrResume.userText();

        SessionAgentBinding binding = historyService
                .findSessionAgentBinding(tenantId, userId, sessionId)
                .orElse(null);
        String sessionAgentId = binding == null ? null : normalizeId(binding.agentId());

        if (sessionAgentId != null) {
            rejectBoundSessionParams(requestAgentId, requestModelId, requestScenarioId, sessionAgentId);
            if (!binding.bound()) {
                definitionService.requireEnabled(sessionAgentId);
                throw new VastCortexBadRequestException(AGENT_SESSION_SNAPSHOT_MISSING);
            }
            return openOrchestratedTurn(
                    tenantId,
                    userId,
                    sessionId,
                    userText,
                    hasResume,
                    input,
                    request.knowledgeHeaders(),
                    binding.configSnapshot(),
                    sessionAgentId,
                    false);
        }

        if (requestAgentId != null) {
            if (binding != null) {
                throw new VastCortexBadRequestException(CANNOT_BIND_EXISTING_UNBOUND);
            }
            if (requestScenarioId != null) {
                throw new VastCortexBadRequestException(AGENT_SCENARIO_MUTUALLY_EXCLUSIVE);
            }
            if (requestModelId != null) {
                throw new VastCortexBadRequestException(MODEL_ID_NOT_ALLOWED_WITH_AGENT);
            }
            AgentDefinitionConfig snapshot = snapshotService.freezeFromDefinition(requestAgentId);
            return openOrchestratedTurn(
                    tenantId,
                    userId,
                    sessionId,
                    userText,
                    hasResume,
                    input,
                    request.knowledgeHeaders(),
                    snapshot,
                    requestAgentId,
                    true);
        }

        // probe：无快照绑定、无编排壳；与编排路径同期切 AG-UI（不做旧 AgentEvent 双方言）
        return openProbeTurn(
                tenantId,
                userId,
                sessionId,
                userText,
                hasResume,
                input,
                requestScenarioId,
                requestModelId,
                request.knowledgeHeaders(),
                enabledMcpNames());
    }

    /** 拒绝旧 confirmResults 字段（Controller 在组装前调用）。 */
    public static void rejectLegacyConfirmResults(boolean present) {
        if (present) {
            throw new VastCortexBadRequestException(LEGACY_CONFIRM_RESULTS);
        }
    }

    private AgentSessionTurnOutcome openProbeTurn(
            String tenantId,
            String userId,
            String sessionId,
            String userText,
            boolean hasResume,
            RunAgentInput input,
            String requestScenarioId,
            String requestModelId,
            Map<String, String> knowledgeHeaders,
            List<String> probeMcps) {
        ChatModelSelection selection = resolveSessionSelection(tenantId, userId, sessionId, requestModelId);
        ensureSelectionAvailable(selection);
        agentMcpBinder.ensure(probeMcps);
        agentMcpBinder.syncShell(probeHarnessAgent.getToolkit());
        SkillFilter skillFilter = scenarioSkillResolver.resolve(requestScenarioId);
        RuntimeContext baseContext = assembler.assemble(
                tenantId, userId, sessionId, knowledgeHeaders, selection);
        // sessionId 与 AG-UI input.threadId 对齐，保证管线写入的 AgentState 与开跑槽位一致
        RuntimeContext runtimeContext = RuntimeContext.builder(baseContext)
                .sessionId(sessionId)
                .put(AgentMcpScope.class, new AgentMcpScope(probeMcps))
                .put(SkillFilter.class, skillFilter)
                .build();
        if (auditSupport != null) {
            auditSupport.bindConsoleProbe(runtimeContext, input.getRunId(), sessionId, userId);
        }
        runtimeContext = skillAutoLoader.ensureForScenario(
                probeHarnessAgent,
                probeHarnessAgent.getToolkit(),
                runtimeContext,
                requestScenarioId);
        String turnModelId = selection.isSystemDefault() ? null : selection.modelId();
        return beginAguiTurn(
                tenantId,
                userId,
                sessionId,
                userText,
                hasResume,
                requestScenarioId,
                turnModelId,
                input,
                probeHarnessAgent,
                runtimeContext,
                null);
    }

    private AgentSessionTurnOutcome openOrchestratedTurn(
            String tenantId,
            String userId,
            String sessionId,
            String userText,
            boolean hasResume,
            RunAgentInput input,
            Map<String, String> knowledgeHeaders,
            AgentDefinitionConfig snapshot,
            String agentId,
            boolean bindOnFirstTurn) {
        PreparedRun prepared = orchestratedRunPreparer.prepare(
                tenantId,
                userId,
                sessionId,
                knowledgeHeaders,
                agentId,
                snapshot,
                AgentRuntimeSurface.CONSOLE);
        RuntimeContext preparedCtx = prepared.runtimeContext();
        RuntimeContext runtimeContext = RuntimeContext.builder(preparedCtx)
                .sessionId(sessionId)
                .build();
        if (auditSupport != null) {
            auditSupport.bindConsoleOrchestrated(
                    runtimeContext,
                    input.getRunId(),
                    sessionId,
                    userId,
                    agentId,
                    resolveAgentName(agentId),
                    snapshot);
        }
        runtimeContext = knowledgeActivator.activate(
                prepared.shell(), prepared.shell().getToolkit(), runtimeContext);
        runtimeContext = skillAutoLoader.ensureForIntent(
                prepared.shell(),
                prepared.shell().getToolkit(),
                runtimeContext,
                userText);
        Runnable bindAction = null;
        if (bindOnFirstTurn) {
            bindAction = () -> historyService.bindAgentIfAbsent(
                    tenantId, userId, sessionId, agentId, snapshot);
        }
        return beginAguiTurn(
                tenantId,
                userId,
                sessionId,
                userText,
                hasResume,
                null,
                snapshot.modelId(),
                input,
                prepared.shell(),
                runtimeContext,
                bindAction);
    }

    private AgentSessionTurnOutcome beginAguiTurn(
            String tenantId,
            String userId,
            String sessionId,
            String userText,
            boolean hasResume,
            String scenarioId,
            String modelId,
            RunAgentInput input,
            Agent agent,
            RuntimeContext runtimeContext,
            Runnable bindAction) {
        String turnLockKey = assembler.composeAgentStateSlotId(tenantId, userId, sessionId);
        AguiTurnResult result = aguiTurnRunner.openStream(new AguiTurnOpenRequest(
                turnLockKey,
                agent,
                runtimeContext,
                input,
                sessionId,
                hasResume,
                () -> historyService.beginTurn(
                        tenantId, userId, sessionId, userText, scenarioId, modelId,
                        AgentSessionSource.CONSOLE),
                bindAction,
                () -> historyService.resolveAskingMessages(tenantId, userId, sessionId)));
        return new AgentSessionTurnOutcome(
                result.events(),
                sessionId,
                tenantId,
                userId,
                modelId,
                scenarioId,
                result.accumulator(),
                result.turnLock(),
                result.processResult(),
                result.resumeContinuation());
    }

    private static RunAgentInput toRunAgentInput(
            String sessionId, String runId, AgentSessionTurnRequest request) {
        List<AguiMessage> messages = request.messages();
        if (messages.isEmpty()) {
            String shortcut = request.message();
            if (shortcut != null && !shortcut.isBlank()) {
                messages = List.of(AguiMessage.userMessage(
                        USER_MESSAGE_ID_PREFIX + UUID.randomUUID(), shortcut.trim()));
            }
        }
        List<AguiResume> resume = request.resume();
        return RunAgentInput.builder()
                .threadId(sessionId)
                .runId(runId)
                .messages(messages)
                .resume(resume)
                .build();
    }

    private ChatModelSelection resolveSessionSelection(
            String tenantId, String userId, String sessionId, String requestModelId) {
        if (requestModelId != null) {
            requireEligibleSessionModel(requestModelId);
            return new ChatModelSelection(requestModelId);
        }
        SessionModelBinding binding = historyService
                .findSessionModelBinding(tenantId, userId, sessionId)
                .orElse(null);
        if (binding != null) {
            String current = binding.modelId();
            if (current != null && !current.isBlank()) {
                return new ChatModelSelection(current);
            }
        }
        return ChatModelSelection.SYSTEM_DEFAULT;
    }

    private List<String> enabledMcpNames() {
        List<RemoteMcpEndpoint> rows = remoteMcpService.listEnabled();
        List<String> names = new ArrayList<>();
        if (rows == null) {
            return names;
        }
        for (RemoteMcpEndpoint row : rows) {
            if (row == null || row.getName() == null || row.getName().isBlank()) {
                continue;
            }
            String name = row.getName().trim();
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        return names;
    }

    private void requireEligibleSessionModel(String modelId) {
        ModelConfig cfg = modelConfigService.findById(modelId).orElse(null);
        if (cfg == null) {
            throw new VastCortexBadRequestException(SESSION_MODEL_NOT_ELIGIBLE);
        }
        ModelType type = cfg.getModelType() == null ? ModelType.CHAT : cfg.getModelType();
        if (type != ModelType.CHAT || !cfg.isEnabled()) {
            throw new VastCortexBadRequestException(SESSION_MODEL_NOT_ELIGIBLE);
        }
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

    private static void rejectBoundSessionParams(
            String requestAgentId, String requestModelId, String requestScenarioId, String boundAgentId) {
        if (requestModelId != null) {
            throw new VastCortexBadRequestException(MODEL_ID_NOT_ALLOWED_ON_BOUND);
        }
        if (requestScenarioId != null) {
            throw new VastCortexBadRequestException(SCENARIO_ID_NOT_ALLOWED_ON_BOUND);
        }
        if (requestAgentId != null && !requestAgentId.equals(boundAgentId)) {
            throw new VastCortexBadRequestException(AGENT_ID_CANNOT_CHANGE);
        }
    }

    private static String requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new VastCortexBadRequestException(message);
        }
        return value.trim();
    }

    private void recordConsoleFailure(
            String runId, String sessionId, String userId, String agentId, RuntimeException error) {
        if (auditSupport == null) {
            return;
        }
        AgentRunAuditContext context = new AgentRunAuditContext();
        context.setRunId(runId);
        context.setSessionId(sessionId);
        context.setSource(AgentSessionSource.CONSOLE);
        context.setUserId(userId);
        if (agentId == null || agentId.isBlank()) {
            context.setAgentId(cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants.PROBE_AGENT_ID);
            context.setAgentName(cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants.PROBE_AGENT_ID);
            context.setSandboxMode("LOCAL");
        } else {
            context.setAgentId(agentId.trim());
            context.setAgentName(resolveAgentName(agentId.trim()));
            context.setSandboxMode(auditSupport.snapshotSandboxMode(agentId.trim()));
        }
        auditSupport.recordPreStreamFailure(context, error);
    }

    private String resolveAgentName(String agentId) {
        if (agentId == null || agentId.isBlank() || definitionService == null) {
            return agentId;
        }
        try {
            return definitionService.findById(agentId)
                    .map(view -> view.name() == null || view.name().isBlank() ? agentId : view.name())
                    .orElse(agentId);
        } catch (RuntimeException e) {
            return agentId;
        }
    }

    private static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }
}
