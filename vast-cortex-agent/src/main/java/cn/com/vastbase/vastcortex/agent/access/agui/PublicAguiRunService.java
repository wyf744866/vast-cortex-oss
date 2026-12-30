package cn.com.vastbase.vastcortex.agent.access.agui;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentAccessGuard;
import cn.com.vastbase.vastcortex.agent.access.PublicAgentConstants;
import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.access.agui.AguiTurnRunner.AguiTurnOpenRequest;
import cn.com.vastbase.vastcortex.agent.access.agui.AguiTurnRunner.AguiTurnResult;
import cn.com.vastbase.vastcortex.agent.access.agui.AguiTurnRunner.UserOrResume;
import cn.com.vastbase.vastcortex.agent.access.session.PublicAgentTurnRecorder;
import cn.com.vastbase.vastcortex.agent.access.session.PublicStoreSessionKeyCodec;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.definition.runtime.OrchestratedRunPreparer;
import cn.com.vastbase.vastcortex.agent.definition.runtime.PreparedRun;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionSnapshotService;
import cn.com.vastbase.vastcortex.agent.toolscope.activate.KnowledgeGroupActivator;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionAgentBinding;
import cn.com.vastbase.vastcortex.agent.skill.load.SkillAutoLoader;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditContext;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditSupport;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.agui.model.RunAgentInput;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;

/**
 * 对外 AG-UI 一轮：身份已解析后的快照冻结、编排准备、开流与落库准备。
 * <p>
 * 开流骨架见 {@link AguiTurnRunner}。
 */
@Service
public class PublicAguiRunService {

    private static final String MISSING_THREAD_ID = "threadId is required";
    private static final String MISSING_RUN_ID = "runId is required";
    private static final String AGENT_BOUND_MISMATCH = "agent_id cannot be changed for existing thread";
    private static final String THREAD_ID_TOO_LONG =
            "threadId exceeds " + PublicAgentConstants.CLIENT_SESSION_ID_MAX_LENGTH + " characters";

    private final PublicAgentAccessGuard accessGuard;
    private final PublicStoreSessionKeyCodec storeSessionKeyCodec;
    private final PublicAgentTurnRecorder turnRecorder;
    private final AgentDefinitionSnapshotService snapshotService;
    private final OrchestratedRunPreparer orchestratedRunPreparer;
    private final RuntimeContextAssembler assembler;
    private final KnowledgeGroupActivator knowledgeActivator;
    private final SkillAutoLoader skillAutoLoader;
    private final AguiTurnRunner aguiTurnRunner;
    private final AgentRunAuditSupport auditSupport;

    public PublicAguiRunService(
            PublicAgentAccessGuard accessGuard,
            PublicStoreSessionKeyCodec storeSessionKeyCodec,
            PublicAgentTurnRecorder turnRecorder,
            AgentDefinitionSnapshotService snapshotService,
            OrchestratedRunPreparer orchestratedRunPreparer,
            RuntimeContextAssembler assembler,
            KnowledgeGroupActivator knowledgeActivator,
            SkillAutoLoader skillAutoLoader,
            AguiTurnRunner aguiTurnRunner) {
        this(
                accessGuard,
                storeSessionKeyCodec,
                turnRecorder,
                snapshotService,
                orchestratedRunPreparer,
                assembler,
                knowledgeActivator,
                skillAutoLoader,
                aguiTurnRunner,
                null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PublicAguiRunService(
            PublicAgentAccessGuard accessGuard,
            PublicStoreSessionKeyCodec storeSessionKeyCodec,
            PublicAgentTurnRecorder turnRecorder,
            AgentDefinitionSnapshotService snapshotService,
            OrchestratedRunPreparer orchestratedRunPreparer,
            RuntimeContextAssembler assembler,
            KnowledgeGroupActivator knowledgeActivator,
            SkillAutoLoader skillAutoLoader,
            AguiTurnRunner aguiTurnRunner,
            AgentRunAuditSupport auditSupport) {
        this.accessGuard = accessGuard;
        this.storeSessionKeyCodec = storeSessionKeyCodec;
        this.turnRecorder = turnRecorder;
        this.snapshotService = snapshotService;
        this.orchestratedRunPreparer = orchestratedRunPreparer;
        this.assembler = assembler;
        this.knowledgeActivator = Objects.requireNonNull(knowledgeActivator, "knowledgeActivator");
        this.skillAutoLoader =
                Objects.requireNonNull(skillAutoLoader, "skillAutoLoader");
        this.aguiTurnRunner = Objects.requireNonNull(aguiTurnRunner, "aguiTurnRunner");
        this.auditSupport = auditSupport;
    }

    public PublicAguiRunOutcome open(
            PublicAgentIdentity identity, String pathAgentId, RunAgentInput input) {
        try {
            return openInternal(identity, pathAgentId, input);
        } catch (RuntimeException e) {
            recordPublicFailure(identity, pathAgentId, input, e);
            throw e;
        }
    }

    private PublicAguiRunOutcome openInternal(
            PublicAgentIdentity identity, String pathAgentId, RunAgentInput input) {
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(input, "input");
        String agentName = accessGuard.requireCallable(pathAgentId).name();
        String clientThreadId = requireNonBlank(input.getThreadId(), MISSING_THREAD_ID);
        String runId = requireNonBlank(input.getRunId(), MISSING_RUN_ID);
        if (clientThreadId.length() > PublicAgentConstants.CLIENT_SESSION_ID_MAX_LENGTH) {
            throw new VastCortexBadRequestException(THREAD_ID_TOO_LONG);
        }
        PublicAgentConstants.requireSafeClientSessionId("threadId", clientThreadId);

        String storeThreadId =
                storeSessionKeyCodec.toStoreSessionId(identity.tenantId(), clientThreadId);
        SessionAgentBinding binding = turnRecorder
                .findBinding(identity, clientThreadId, AgentSessionSource.AGUI)
                .orElse(null);
        AgentDefinitionConfig snapshot;
        boolean bindOnFirstTurn;
        if (binding != null && binding.bound()) {
            if (!pathAgentId.equals(binding.agentId())) {
                throw new VastCortexBadRequestException(AGENT_BOUND_MISMATCH);
            }
            snapshot = binding.configSnapshot();
            bindOnFirstTurn = false;
        } else {
            snapshot = snapshotService.freezeFromDefinition(pathAgentId);
            bindOnFirstTurn = true;
        }

        RunAgentInput storeInput = copyWithThreadId(input, storeThreadId, runId);
        UserOrResume userOrResume = aguiTurnRunner.requireUserOrResume(storeInput);
        boolean hasResume = userOrResume.hasResume();
        String userText = userOrResume.userText();

        String slotId = assembler.composeAgentStateSlotId(
                identity.tenantId(), identity.userId(), clientThreadId);
        PreparedRun prepared = orchestratedRunPreparer.prepare(
                identity.tenantId(),
                identity.userId(),
                clientThreadId,
                Map.of(),
                pathAgentId,
                snapshot,
                AgentRuntimeSurface.PUBLIC);
        RuntimeContext preparedCtx = prepared.runtimeContext();
        RuntimeContext runtimeContext = RuntimeContext.builder(preparedCtx)
                .sessionId(storeThreadId)
                .build();
        if (auditSupport != null) {
            auditSupport.bindPublic(
                    runtimeContext,
                    runId,
                    clientThreadId,
                    AgentSessionSource.AGUI,
                    pathAgentId,
                    agentName,
                    snapshot,
                    identity.apiKeyId(),
                    identity.userId());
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
            bindAction = () -> turnRecorder.bindAgentIfAbsent(
                    identity,
                    clientThreadId,
                    pathAgentId,
                    snapshot,
                    AgentSessionSource.AGUI);
        }
        AguiTurnResult result = aguiTurnRunner.openStream(new AguiTurnOpenRequest(
                slotId,
                prepared.shell(),
                runtimeContext,
                storeInput,
                pathAgentId,
                hasResume,
                () -> turnRecorder.beginUserTurn(
                        identity,
                        clientThreadId,
                        userText,
                        snapshot.modelId(),
                        AgentSessionSource.AGUI),
                bindAction,
                () -> turnRecorder.resolveAskingMessages(identity, clientThreadId)));
        return new PublicAguiRunOutcome(
                result.events(),
                clientThreadId,
                storeThreadId,
                snapshot.modelId(),
                result.accumulator(),
                result.turnLock(),
                result.processResult(),
                result.resumeContinuation());
    }

    private static RunAgentInput copyWithThreadId(RunAgentInput input, String threadId, String runId) {
        return RunAgentInput.builder()
                .threadId(threadId)
                .runId(runId)
                .messages(input.getMessages())
                .tools(input.getTools())
                .context(input.getContext())
                .state(input.getState())
                .forwardedProps(input.getForwardedProps())
                .resume(input.getResume())
                .build();
    }

    private void recordPublicFailure(
            PublicAgentIdentity identity,
            String pathAgentId,
            RunAgentInput input,
            RuntimeException error) {
        if (auditSupport == null || input == null || input.getRunId() == null || input.getRunId().isBlank()) {
            return;
        }
        AgentRunAuditContext context = new AgentRunAuditContext();
        context.setRunId(input.getRunId().trim());
        context.setSessionId(input.getThreadId());
        context.setSource(AgentSessionSource.AGUI);
        context.setAgentId(pathAgentId);
        context.setAgentName(pathAgentId);
        if (auditSupport != null) {
            context.setAgentName(auditSupport.snapshotName(pathAgentId));
            context.setSandboxMode(auditSupport.snapshotSandboxMode(pathAgentId));
        }
        if (identity != null) {
            context.setApiKeyId(identity.apiKeyId());
            context.setEndUserId(identity.userId());
        }
        auditSupport.recordPreStreamFailure(context, error);
    }

    private static String requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new VastCortexBadRequestException(message);
        }
        return value.trim();
    }
}
