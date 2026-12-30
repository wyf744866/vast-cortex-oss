package cn.com.vastbase.vastcortex.agent.access.protocol;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentAccessGuard;
import cn.com.vastbase.vastcortex.agent.access.PublicAgentConstants;
import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.access.session.PublicAgentTurnRecorder;
import cn.com.vastbase.vastcortex.agent.access.session.PublicStoreSessionKeyCodec;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeSurface;
import cn.com.vastbase.vastcortex.agent.definition.runtime.OrchestratedRunPreparer;
import cn.com.vastbase.vastcortex.agent.definition.runtime.PreparedRun;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionSnapshotService;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditContext;
import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditSupport;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.extensions.agentprotocol.AgentFactory;
import io.agentscope.extensions.agentprotocol.AgentProtocolProperties;
import io.agentscope.extensions.agentprotocol.AgentProtocolTaskEventBus;
import io.agentscope.extensions.agentprotocol.AgentProtocolTaskStore;
import io.agentscope.extensions.agentprotocol.AgentRequest;
import io.agentscope.extensions.agentprotocol.RuntimeContextCustomizer;
import io.agentscope.extensions.agentprotocol.WorkspaceProtocolTaskRepository;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.subagent.protocol.RemoteAgentEvent;
import io.agentscope.harness.agent.subagent.protocol.RemoteConfirmDecision;
import io.agentscope.harness.agent.subagent.protocol.RemoteEventType;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 对外 Agent Protocol：自建任务仓，入站改写 task_id，出站还原；落库与编排准备。
 */
@Service
public class PublicAgentProtocolService {

    private static final Logger log = LoggerFactory.getLogger(PublicAgentProtocolService.class);
    private static final int EVENT_BUS_REPLAY_BUFFER = 256;
    private static final String TASK_NOT_FOUND = "task not found";
    private static final String RESUME_RUNTIME_UNAVAILABLE =
            "task runtime unavailable; resume does not survive process restart";

    private final AgentProperties agentProperties;
    private final PublicAgentAccessGuard accessGuard;
    private final PublicStoreSessionKeyCodec storeSessionKeyCodec;
    private final PublicAgentTurnRecorder turnRecorder;
    private final AgentDefinitionSnapshotService snapshotService;
    private final OrchestratedRunPreparer orchestratedRunPreparer;
    private final AgentRunAuditSupport auditSupport;

    private final ConcurrentMap<String, ProtocolRunContext> runs = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Object> submitLocks = new ConcurrentHashMap<>();
    private AgentProtocolTaskStore taskStore;
    private WorkspaceProtocolTaskRepository taskRepository;

    public PublicAgentProtocolService(
            AgentProperties agentProperties,
            PublicAgentAccessGuard accessGuard,
            PublicStoreSessionKeyCodec storeSessionKeyCodec,
            PublicAgentTurnRecorder turnRecorder,
            AgentDefinitionSnapshotService snapshotService,
            OrchestratedRunPreparer orchestratedRunPreparer) {
        this(
                agentProperties,
                accessGuard,
                storeSessionKeyCodec,
                turnRecorder,
                snapshotService,
                orchestratedRunPreparer,
                null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PublicAgentProtocolService(
            AgentProperties agentProperties,
            PublicAgentAccessGuard accessGuard,
            PublicStoreSessionKeyCodec storeSessionKeyCodec,
            PublicAgentTurnRecorder turnRecorder,
            AgentDefinitionSnapshotService snapshotService,
            OrchestratedRunPreparer orchestratedRunPreparer,
            AgentRunAuditSupport auditSupport) {
        this.agentProperties = agentProperties;
        this.accessGuard = accessGuard;
        this.storeSessionKeyCodec = storeSessionKeyCodec;
        this.turnRecorder = turnRecorder;
        this.snapshotService = snapshotService;
        this.orchestratedRunPreparer = orchestratedRunPreparer;
        this.auditSupport = auditSupport;
    }

    @PostConstruct
    void initStore() throws IOException {
        Path taskDir = agentProperties.agentProtocolTaskPath();
        Files.createDirectories(taskDir);
        this.taskRepository = new WorkspaceProtocolTaskRepository(taskDir);
        AgentProtocolProperties properties = new AgentProtocolProperties();
        properties.setEnabled(false);
        properties.setHitlEnabled(true);
        properties.setStreamingEnabled(true);
        properties.setTaskStorePath(taskDir.toString());
        AgentFactory factory = this::resolveAgent;
        RuntimeContextCustomizer customizer = this::customizeContext;
        this.taskStore = new AgentProtocolTaskStore(
                factory,
                taskRepository,
                new AgentProtocolTaskEventBus(EVENT_BUS_REPLAY_BUFFER),
                properties,
                List.of(customizer));
        log.info("Agent Protocol task store ready at {}", taskDir.toAbsolutePath());
    }

    public Map<String, Object> submit(
            PublicAgentIdentity identity,
            String agentId,
            String input,
            String clientTaskIdOrNull,
            Map<String, Object> context) {
        Objects.requireNonNull(identity, "identity");
        accessGuard.requireCallable(agentId);
        if (input == null || input.isBlank()) {
            throw new VastCortexBadRequestException("input is required");
        }
        String clientTaskId = clientTaskIdOrNull;
        if (clientTaskId == null || clientTaskId.isBlank()) {
            clientTaskId = UUID.randomUUID().toString().replace("-", "");
        } else {
            clientTaskId = clientTaskId.trim();
            if (clientTaskId.length() > PublicAgentConstants.CLIENT_SESSION_ID_MAX_LENGTH) {
                throw new VastCortexBadRequestException(
                        "task_id exceeds " + PublicAgentConstants.CLIENT_SESSION_ID_MAX_LENGTH
                                + " characters");
            }
            PublicAgentConstants.requireSafeClientSessionId("task_id", clientTaskId);
        }
        String storeTaskId =
                storeSessionKeyCodec.toStoreSessionId(identity.tenantId(), clientTaskId);
        Object lock = submitLocks.computeIfAbsent(storeTaskId, key -> new Object());
        synchronized (lock) {
            try {
                return submitLocked(identity, agentId, input, clientTaskId, storeTaskId, context);
            } finally {
                submitLocks.remove(storeTaskId, lock);
            }
        }
    }

    private Map<String, Object> submitLocked(
            PublicAgentIdentity identity,
            String agentId,
            String input,
            String clientTaskId,
            String storeTaskId,
            Map<String, Object> context) {
        if (taskRepository.find(storeTaskId).isPresent() || runs.containsKey(storeTaskId)) {
            throw new VastCortexConflictException("task_id already exists: " + clientTaskId);
        }
        AgentDefinitionConfig snapshot;
        try {
            snapshot = snapshotService.freezeFromDefinition(agentId);
        } catch (RuntimeException e) {
            recordProtocolFailure(identity, clientTaskId, agentId, e);
            throw e;
        }
        ProtocolRunContext run = new ProtocolRunContext(
                identity, clientTaskId, storeTaskId, agentId, snapshot);
        runs.put(storeTaskId, run);
        Disposable terminalWatch = null;
        try {
            turnRecorder.beginUserTurn(
                    identity,
                    clientTaskId,
                    input,
                    snapshot.modelId(),
                    AgentSessionSource.AGENT_PROTOCOL);
            turnRecorder.bindAgentIfAbsent(
                    identity,
                    clientTaskId,
                    agentId,
                    snapshot,
                    AgentSessionSource.AGENT_PROTOCOL);
            // 先订阅再 submit，避免快失败终态事件在订阅前发完
            terminalWatch = watchTerminal(run);
            try {
                taskStore.submit(storeTaskId, agentId, input, sanitizeContext(context));
            } catch (IllegalStateException e) {
                throw new VastCortexConflictException(e.getMessage());
            }
        } catch (RuntimeException ex) {
            disposeQuietly(terminalWatch);
            runs.remove(storeTaskId, run);
            recordProtocolFailure(identity, clientTaskId, agentId, ex);
            throw ex;
        }
        // 订阅晚到时的兜底：仓内已是终态则直接补记
        finishIfAlreadyTerminal(run);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("task_id", clientTaskId);
        body.put("status", "pending");
        return body;
    }

    public Map<String, Object> get(PublicAgentIdentity identity, String clientTaskId) {
        String storeTaskId = requireOwnedStoreId(identity, clientTaskId);
        return rewriteSnapshot(identity, clientTaskId, taskStore.snapshot(storeTaskId));
    }

    public Map<String, Object> waitFor(
            PublicAgentIdentity identity, String clientTaskId, long timeoutSeconds) throws Exception {
        String storeTaskId = requireOwnedStoreId(identity, clientTaskId);
        long cappedSeconds = timeoutSeconds;
        if (cappedSeconds <= 0) {
            throw new VastCortexBadRequestException(
                    "timeout_seconds must be a positive integer");
        }
        long maxSeconds = PublicAgentConstants.PROTOCOL_WAIT_TIMEOUT_MAX_MS / 1000L;
        if (cappedSeconds > maxSeconds) {
            cappedSeconds = maxSeconds;
        }
        Map<String, Object> snapshot = taskStore.waitFor(storeTaskId, cappedSeconds * 1000L);
        return rewriteSnapshot(identity, clientTaskId, snapshot);
    }

    public void cancel(PublicAgentIdentity identity, String clientTaskId) {
        String storeTaskId = requireOwnedStoreId(identity, clientTaskId);
        taskStore.cancel(storeTaskId);
        ProtocolRunContext run = runs.get(storeTaskId);
        if (run != null && !run.persistedTerminal) {
            finishAssistant(run, "", FinishReason.ABORTED, "cancelled", "task cancelled");
        } else if (run == null) {
            recordProtocolCanceled(identity, clientTaskId);
        }
    }

    public Flux<RemoteAgentEvent> events(
            PublicAgentIdentity identity, String clientTaskId, long fromSeq) {
        String storeTaskId = requireOwnedStoreId(identity, clientTaskId);
        return taskStore.eventBus().subscribe(storeTaskId, fromSeq);
    }

    public Map<String, Object> resume(
            PublicAgentIdentity identity,
            String clientTaskId,
            List<RemoteConfirmDecision> decisions) {
        String storeTaskId = requireOwnedStoreId(identity, clientTaskId);
        ProtocolRunContext run = runs.get(storeTaskId);
        if (run == null) {
            throw new VastCortexConflictException(RESUME_RUNTIME_UNAVAILABLE);
        }
        try {
            taskStore.resume(storeTaskId, decisions == null ? List.of() : decisions);
        } catch (IllegalStateException e) {
            throw new VastCortexConflictException(e.getMessage());
        }
        run.terminalWatch = watchTerminal(run);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("task_id", clientTaskId);
        body.put("status", "running");
        return body;
    }

    private HarnessAgent resolveAgent(AgentRequest request) {
        ProtocolRunContext run = requireRun(request.taskId());
        PreparedRun prepared = ensurePrepared(run);
        return prepared.shell();
    }

    private void customizeContext(AgentRequest request, RuntimeContext.Builder builder) {
        ProtocolRunContext run = requireRun(request.taskId());
        PreparedRun prepared = ensurePrepared(run);
        builder.from(prepared.runtimeContext());
        builder.userId(run.identity.userId());
        builder.sessionId(run.storeTaskId);
        if (auditSupport != null) {
            RuntimeContext built = builder.build();
            auditSupport.bindPublic(
                    built,
                    run.clientTaskId,
                    run.clientTaskId,
                    AgentSessionSource.AGENT_PROTOCOL,
                    run.agentId,
                    auditSupport.snapshotName(run.agentId),
                    run.snapshot,
                    run.identity.apiKeyId(),
                    run.identity.userId());
            run.auditContext = auditSupport.contextOf(built);
            builder.from(built);
        }
    }

    private PreparedRun ensurePrepared(ProtocolRunContext run) {
        PreparedRun existing = run.prepared;
        if (existing != null) {
            return existing;
        }
        synchronized (run) {
            if (run.prepared != null) {
                return run.prepared;
            }
            try {
                PreparedRun prepared = orchestratedRunPreparer.prepare(
                        run.identity.tenantId(),
                        run.identity.userId(),
                        run.clientTaskId,
                        Map.of(),
                        run.agentId,
                        run.snapshot,
                        AgentRuntimeSurface.PUBLIC);
                run.prepared = prepared;
                return prepared;
            } catch (RuntimeException e) {
                recordProtocolFailure(run.identity, run.clientTaskId, run.agentId, e);
                throw e;
            }
        }
    }

    private Disposable watchTerminal(ProtocolRunContext run) {
        Disposable previous = run.terminalWatch;
        disposeQuietly(previous);
        Disposable subscription = taskStore.eventBus()
                .subscribe(run.storeTaskId, 0L)
                .filter(this::isTerminalEvent)
                .next()
                .subscribe(
                        event -> onTerminalEvent(run, event),
                        error -> log.debug(
                                "protocol terminal watch ended taskId={}: {}",
                                run.clientTaskId,
                                error.toString()));
        run.terminalWatch = subscription;
        return subscription;
    }

    private static void disposeQuietly(Disposable disposable) {
        if (disposable == null || disposable.isDisposed()) {
            return;
        }
        try {
            disposable.dispose();
        } catch (Exception ignored) {
            // ignore
        }
    }

    private void finishIfAlreadyTerminal(ProtocolRunContext run) {
        if (run.persistedTerminal) {
            return;
        }
        Map<String, Object> snap = taskStore.snapshot(run.storeTaskId);
        if (snap == null) {
            return;
        }
        String status = snap.get("status") == null ? "" : String.valueOf(snap.get("status"));
        if (!isTerminalStatus(status)) {
            return;
        }
        FinishReason reason = FinishReason.DONE;
        String errorCode = null;
        String errorMessage = null;
        String content = "";
        if ("failed".equalsIgnoreCase(status) || "error".equalsIgnoreCase(status)) {
            reason = FinishReason.ERROR;
            errorCode = "run_error";
            Object err = snap.get("error");
            errorMessage = err == null ? null : String.valueOf(err);
        } else if ("cancelled".equalsIgnoreCase(status)) {
            reason = FinishReason.ABORTED;
            errorCode = "cancelled";
            errorMessage = "task cancelled";
        } else {
            Object result = snap.get("result");
            if (result != null) {
                content = String.valueOf(result);
            }
        }
        finishAssistant(run, content, reason, errorCode, errorMessage);
    }

    private static boolean isTerminalStatus(String status) {
        return "success".equalsIgnoreCase(status)
                || "failed".equalsIgnoreCase(status)
                || "cancelled".equalsIgnoreCase(status)
                || "error".equalsIgnoreCase(status);
    }

    private boolean isTerminalEvent(RemoteAgentEvent event) {
        if (event == null || event.getType() == null) {
            return false;
        }
        RemoteEventType type = event.getType();
        return type == RemoteEventType.RUN_FINISHED
                || type == RemoteEventType.RUN_ERROR
                || (type == RemoteEventType.STATUS
                        && event.getStatus() != null
                        && isTerminalStatus(event.getStatus()));
    }

    private void onTerminalEvent(ProtocolRunContext run, RemoteAgentEvent event) {
        if (run.persistedTerminal) {
            return;
        }
        FinishReason reason = FinishReason.DONE;
        String errorCode = null;
        String errorMessage = null;
        String content = "";
        if (event.getType() == RemoteEventType.RUN_ERROR
                || (event.getStatus() != null && "failed".equalsIgnoreCase(event.getStatus()))) {
            reason = FinishReason.ERROR;
            errorCode = "run_error";
            errorMessage = event.getError();
        } else if (event.getStatus() != null && "cancelled".equalsIgnoreCase(event.getStatus())) {
            reason = FinishReason.ABORTED;
            errorCode = "cancelled";
            errorMessage = "task cancelled";
        } else {
            Map<String, Object> snap = taskStore.snapshot(run.storeTaskId);
            Object result = snap.get("result");
            if (result != null) {
                content = String.valueOf(result);
            }
        }
        finishAssistant(run, content, reason, errorCode, errorMessage);
    }

    private void finishAssistant(
            ProtocolRunContext run,
            String content,
            FinishReason reason,
            String errorCode,
            String errorMessage) {
        synchronized (run) {
            if (run.persistedTerminal) {
                return;
            }
            run.persistedTerminal = true;
        }
        recordProtocolTerminal(run, reason, errorCode);
        turnRecorder.finishAssistantTurn(
                run.identity,
                run.clientTaskId,
                content,
                run.snapshot.modelId(),
                reason,
                errorCode,
                errorMessage);
        disposeQuietly(run.terminalWatch);
        run.terminalWatch = null;
        runs.remove(run.storeTaskId, run);
    }

    private String requireOwnedStoreId(PublicAgentIdentity identity, String clientTaskId) {
        if (clientTaskId == null || clientTaskId.isBlank()) {
            throw new VastCortexBadRequestException("task_id is required");
        }
        String trimmed = clientTaskId.trim();
        PublicAgentConstants.requireSafeClientSessionId("task_id", trimmed);
        String storeTaskId = storeSessionKeyCodec.toStoreSessionId(identity.tenantId(), trimmed);
        if (taskRepository.find(storeTaskId).isEmpty()) {
            throw new VastCortexNotFoundException(TASK_NOT_FOUND);
        }
        return storeTaskId;
    }

    private ProtocolRunContext requireRun(String storeTaskId) {
        ProtocolRunContext run = runs.get(storeTaskId);
        if (run == null) {
            throw new VastCortexNotFoundException(TASK_NOT_FOUND);
        }
        return run;
    }

    private Map<String, Object> rewriteSnapshot(
            PublicAgentIdentity identity, String clientTaskId, Map<String, Object> snapshot) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (snapshot != null) {
            out.putAll(snapshot);
        }
        out.put("task_id", clientTaskId);
        Object status = out.get("status");
        Object error = out.get("error");
        if ("error".equals(String.valueOf(status))
                && error != null
                && String.valueOf(error).contains("task not found")) {
            throw new VastCortexNotFoundException(TASK_NOT_FOUND);
        }
        return out;
    }

    private void recordProtocolFailure(
            PublicAgentIdentity identity, String taskId, String agentId, RuntimeException error) {
        if (auditSupport == null || taskId == null || taskId.isBlank()) {
            return;
        }
        AgentRunAuditContext context = protocolContext(identity, taskId, agentId);
        context.setAgentName(auditSupport.snapshotName(agentId));
        context.setSandboxMode(auditSupport.snapshotSandboxMode(agentId));
        auditSupport.recordPreStreamFailure(context, error);
    }

    private void recordProtocolCanceled(PublicAgentIdentity identity, String taskId) {
        if (auditSupport == null) {
            return;
        }
        auditSupport.recordCanceled(protocolContext(identity, taskId, null), "cancelled");
    }

    private void recordProtocolTerminal(ProtocolRunContext run, FinishReason reason, String errorCode) {
        if (auditSupport == null || run == null) {
            return;
        }
        AgentRunAuditContext context = run.auditContext;
        if (context == null) {
            context = protocolContext(run.identity, run.clientTaskId, run.agentId);
            context.setAgentName(auditSupport.snapshotName(run.agentId));
            context.setSandboxMode(auditSupport.snapshotSandboxMode(run.agentId));
        }
        if (reason == FinishReason.ABORTED) {
            auditSupport.submit(context, AgentRunAuditContext.STATUS_CANCELED, errorCode);
            return;
        }
        if (reason == FinishReason.ERROR || reason == FinishReason.TIMEOUT) {
            auditSupport.submit(context, AgentRunAuditContext.STATUS_FAILED, errorCode);
            return;
        }
        if (reason == FinishReason.ASKING) {
            auditSupport.submit(context, AgentRunAuditContext.STATUS_COMPLETED, "agui_interrupt");
            return;
        }
        auditSupport.submit(context, AgentRunAuditContext.STATUS_COMPLETED, errorCode);
    }

    private static AgentRunAuditContext protocolContext(
            PublicAgentIdentity identity, String taskId, String agentId) {
        AgentRunAuditContext context = new AgentRunAuditContext();
        context.setRunId(taskId);
        context.setSessionId(taskId);
        context.setSource(AgentSessionSource.AGENT_PROTOCOL);
        context.setAgentId(agentId);
        context.setAgentName(agentId);
        context.setStartedAt(Instant.now());
        context.setTurnId(UUID.randomUUID().toString());
        if (identity != null) {
            context.setApiKeyId(identity.apiKeyId());
            context.setEndUserId(identity.userId());
        }
        return context;
    }

    private static Map<String, Object> sanitizeContext(Map<String, Object> context) {
        if (context == null || context.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> copy = new LinkedHashMap<>(context);
        // 服务端身份为准，丢掉调用方自报的 user_id
        copy.remove("user_id");
        return copy;
    }

    private static final class ProtocolRunContext {
        private final PublicAgentIdentity identity;
        private final String clientTaskId;
        private final String storeTaskId;
        private final String agentId;
        private final AgentDefinitionConfig snapshot;
        private volatile PreparedRun prepared;
        private volatile boolean persistedTerminal;
        private volatile Disposable terminalWatch;
        private volatile AgentRunAuditContext auditContext;

        private ProtocolRunContext(
                PublicAgentIdentity identity,
                String clientTaskId,
                String storeTaskId,
                String agentId,
                AgentDefinitionConfig snapshot) {
            this.identity = identity;
            this.clientTaskId = clientTaskId;
            this.storeTaskId = storeTaskId;
            this.agentId = agentId;
            this.snapshot = snapshot;
        }
    }
}
