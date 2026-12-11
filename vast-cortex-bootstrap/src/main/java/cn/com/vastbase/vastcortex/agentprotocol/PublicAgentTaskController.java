package cn.com.vastbase.vastcortex.agentprotocol;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentConstants;
import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.access.protocol.PublicAgentProtocolService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyAuditSupport;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.harness.agent.subagent.protocol.RemoteAgentEvent;
import io.agentscope.harness.agent.subagent.protocol.RemoteConfirmDecision;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 对外 Agent Protocol 入口（挂在 {@code /api/v1/tasks/**}，由业务 Key 拦截器覆盖）。
 */
@Tag(name = "Public Agent Protocol", description = "对外编排 Agent 任务协议")
@RestController
@RequestMapping("/api/v1/tasks")
public class PublicAgentTaskController {

    private static final Logger log = LoggerFactory.getLogger(PublicAgentTaskController.class);
    private static final long DEFAULT_WAIT_SECONDS =
            PublicAgentConstants.PROTOCOL_WAIT_TIMEOUT_DEFAULT_SECONDS;
    private static final long SSE_TIMEOUT_MS = PublicAgentConstants.AGUI_SSE_IDLE_TIMEOUT_MS;

    private final PublicAgentProtocolService protocolService;
    private final ObjectMapper objectMapper;

    public PublicAgentTaskController(
            PublicAgentProtocolService protocolService, ObjectMapper objectMapper) {
        this.protocolService = protocolService;
        this.objectMapper = objectMapper;
    }

    @Operation(summary = "提交任务")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> submit(
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        PublicAgentIdentity identity = resolveIdentity(request);
        String agentId = stringVal(body.get("agent_id"));
        String input = stringVal(body.get("input"));
        String taskId = stringVal(body.get("task_id"));
        if (agentId == null || agentId.isBlank()) {
            throw new VastCortexBadRequestException("agent_id is required");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> context =
                body.get("context") instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
        return protocolService.submit(identity, agentId, input, taskId, context);
    }

    @Operation(summary = "查询任务快照")
    @GetMapping("/{taskId}")
    public Map<String, Object> get(
            @PathVariable("taskId") String taskId, HttpServletRequest request) {
        return protocolService.get(resolveIdentity(request), taskId);
    }

    @Operation(summary = "等待任务终态或待确认")
    @GetMapping("/{taskId}/wait")
    public Map<String, Object> waitFor(
            @PathVariable("taskId") String taskId,
            @RequestParam(name = "timeout_seconds", required = false) Long timeoutSeconds,
            HttpServletRequest request)
            throws Exception {
        long timeout = timeoutSeconds == null ? DEFAULT_WAIT_SECONDS : timeoutSeconds;
        return protocolService.waitFor(resolveIdentity(request), taskId, timeout);
    }

    @Operation(summary = "取消任务")
    @PostMapping("/{taskId}/cancel")
    public ResponseEntity<Void> cancel(
            @PathVariable("taskId") String taskId, HttpServletRequest request) {
        protocolService.cancel(resolveIdentity(request), taskId);
        return ResponseEntity.ok().build();
    }

    @Operation(summary = "任务事件流（SSE）")
    @GetMapping(value = "/{taskId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(
            @PathVariable("taskId") String taskId,
            @RequestParam(name = "from_seq", required = false) Long fromSeq,
            @RequestHeader(name = "Last-Event-ID", required = false) String lastEventId,
            HttpServletRequest request) {
        PublicAgentIdentity identity = resolveIdentity(request);
        long from = 0L;
        if (fromSeq != null && fromSeq > 0) {
            from = fromSeq;
        } else if (lastEventId != null && !lastEventId.isBlank()) {
            try {
                from = Long.parseLong(lastEventId.trim());
            } catch (NumberFormatException ignored) {
                // keep 0
            }
        }
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        AtomicBoolean done = new AtomicBoolean(false);
        Disposable subscription = protocolService.events(identity, taskId, from).subscribe(
                event -> {
                    try {
                        emitter.send(toSseEvent(event));
                    } catch (IOException ex) {
                        if (done.compareAndSet(false, true)) {
                            emitter.completeWithError(ex);
                        }
                    }
                },
                error -> {
                    if (done.compareAndSet(false, true)) {
                        log.warn("protocol events error taskId={}: {}", taskId, error.toString());
                        emitter.completeWithError(error);
                    }
                },
                () -> {
                    if (done.compareAndSet(false, true)) {
                        emitter.complete();
                    }
                });
        emitter.onCompletion(subscription::dispose);
        emitter.onTimeout(() -> {
            subscription.dispose();
            emitter.complete();
        });
        emitter.onError(error -> subscription.dispose());
        return emitter;
    }

    @Operation(summary = "人工确认后续跑")
    @PostMapping(value = "/{taskId}/resume", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> resume(
            @PathVariable("taskId") String taskId,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        List<RemoteConfirmDecision> decisions = parseDecisions(body == null ? null : body.get("decisions"));
        return protocolService.resume(resolveIdentity(request), taskId, decisions);
    }

    private PublicAgentIdentity resolveIdentity(HttpServletRequest request) {
        String apiKeyId = ApiKeyAuditSupport.apiKeyIdOf(request);
        if (apiKeyId == null) {
            throw new VastCortexBadRequestException("api key id is required");
        }
        String endUser = request.getHeader(PublicAgentConstants.END_USER_ID_HEADER);
        return PublicAgentIdentity.fromApiKey(apiKeyId, endUser);
    }

    private SseEmitter.SseEventBuilder toSseEvent(RemoteAgentEvent event) throws JsonProcessingException {
        String data = objectMapper.writeValueAsString(event);
        String type = event.getType() != null ? event.getType().name() : "message";
        return SseEmitter.event()
                .id(String.valueOf(event.getSeq()))
                .name(type)
                .data(data, MediaType.APPLICATION_JSON);
    }

    @SuppressWarnings("unchecked")
    private static List<RemoteConfirmDecision> parseDecisions(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<RemoteConfirmDecision> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            Object callId = map.get("toolCallId");
            if (callId == null) {
                callId = map.get("tool_call_id");
            }
            if (callId == null) {
                continue;
            }
            boolean approved = Boolean.TRUE.equals(map.get("approved"));
            String reason = map.get("reason") == null ? null : String.valueOf(map.get("reason"));
            out.add(new RemoteConfirmDecision(String.valueOf(callId), approved, reason));
        }
        return out;
    }

    private static String stringVal(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }
}
