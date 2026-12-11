package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.access.agui.AguiHitlMessageSupport;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.session.AgentSessionService;
import cn.com.vastbase.vastcortex.agent.session.AgentSessionTurnOutcome;
import cn.com.vastbase.vastcortex.agent.session.AgentSessionTurnRequest;
import cn.com.vastbase.vastcortex.agent.session.history.AgentSessionHistoryConstants;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMessageRecord;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMetaRecord;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.api.dto.AgentSessionPatchRequest;
import cn.com.vastbase.vastcortex.api.dto.AgentSessionRequest;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexHistoryUnavailableException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthSupport;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthSupport.AgentIdentity;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthSupport.AgentOwner;
import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.llm.service.LlmProviderService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.support.agentsse.AguiSseEmitterBridge;
import cn.com.vastbase.vastcortex.support.agentsse.AguiSseEmitterBridge.AguiSseBridgeRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Agent 会话 HTTP 入口：鉴权、取头、桥接 SSE / 历史 CRUD；对话业务在 {@link AgentSessionService}。
 */
@Tag(name = "Agent 会话", description = "控制台「测一测」SSE 问答与会话历史。"
        + "鉴权：仅控制台登录 JWT（userId=subject）。"
        + "默认头名：X-Session-Id；X-Tenant-Id 已忽略（固定站点缺省 tenant）。"
        + "列表/历史/PATCH/DELETE 不要求 X-Session-Id（path 或查询自身标识）。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/agent")
public class AgentSessionController {

    private static final String ERROR_NOT_IMPLEMENTED = "not_implemented";
    private static final String SKILL_CALL_MESSAGE =
            "explicit skill invocation is not available; use POST /api/v1/agent/sessions";
    private static final String PINNED_LIMIT_MESSAGE =
            "置顶数量已达上限，请先取消部分置顶";

    private final AgentProperties properties;
    private final ChatGateway chatGateway;
    private final AgentAuthSupport agentAuthSupport;
    private final AgentSessionService agentSessionService;
    private final AgentSessionHistoryService historyService;
    private final AguiSseEmitterBridge aguiSseEmitterBridge;
    private final ModelConfigService modelConfigService;
    private final LlmProviderService llmProviderService;

    public AgentSessionController(
            AgentProperties properties,
            ChatGateway chatGateway,
            AgentAuthSupport agentAuthSupport,
            AgentSessionService agentSessionService,
            AgentSessionHistoryService historyService,
            AguiSseEmitterBridge aguiSseEmitterBridge,
            ModelConfigService modelConfigService,
            LlmProviderService llmProviderService) {
        this.properties = properties;
        this.chatGateway = chatGateway;
        this.agentAuthSupport = agentAuthSupport;
        this.agentSessionService = agentSessionService;
        this.historyService = historyService;
        this.aguiSseEmitterBridge = aguiSseEmitterBridge;
        this.modelConfigService = modelConfigService;
        this.llmProviderService = llmProviderService;
    }

    @Operation(summary = "提交会话消息（AG-UI SSE）",
            description = "JWT + X-Session-Id 开流；内部走 AguiRequestProcessor，响应为 AG-UI 事件。"
                    + "HITL 用 resume[]（payload.approved）；不再接受 confirmResults。"
                    + "可选 modelId（仅 probe）/ agentId（编排）/ scenarioId（仅 probe）。",
            parameters = {
                    @Parameter(name = "X-Session-Id", in = ParameterIn.HEADER, required = true,
                            description = "会话 id，映射为 AG-UI threadId（不做 Key 租户改写）"),
                    @Parameter(name = "X-Tenant-Id", in = ParameterIn.HEADER, required = false,
                            description = "已忽略：JWT 面固定使用站点缺省 tenant")
            })
    @ApiResponses({
            @ApiResponse(responseCode = "200",
                    description = "SSE 流（text/event-stream），事件为 AG-UI JSON（type=RUN_STARTED 等）"),
            @ApiResponse(responseCode = "400", description = "请求体校验失败 / 拒 confirmResults / 缺 user 与 resume"),
            @ApiResponse(responseCode = "401", description = "未鉴权"),
            @ApiResponse(responseCode = "409", description = "同会话 turn 进行中"),
    })
    @PostMapping(value = "/sessions", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter session(
            @Valid @RequestBody AgentSessionRequest body, HttpServletRequest request) {
        AgentIdentity identity = agentAuthSupport.resolve(request, properties);
        String tenantId = effectiveTenant(identity.tenantId());
        AgentSessionService.rejectLegacyConfirmResults(
                body.getConfirmResults() != null && !body.getConfirmResults().isEmpty());
        AgentSessionTurnRequest turnRequest = new AgentSessionTurnRequest(
                tenantId,
                identity.userId(),
                identity.sessionId(),
                body.getRunId(),
                body.getMessage(),
                body.getMessages(),
                body.getResume(),
                body.getAgentId(),
                body.getScenarioId(),
                body.getModelId(),
                knowledgeHeaders(request));
        AgentSessionTurnOutcome outcome = agentSessionService.openTurn(turnRequest);
        return aguiSseEmitterBridge.bridge(new AguiSseBridgeRequest(
                outcome.events(),
                outcome.sessionId(),
                outcome.sessionId(),
                outcome.accumulator(),
                outcome.turnLock(),
                outcome.processResult(),
                snap -> {
                    if (outcome.resumeContinuation()) {
                        historyService.finishResumeTurn(
                                outcome.tenantId(),
                                outcome.userId(),
                                outcome.sessionId(),
                                snap.content(),
                                null,
                                snap.toolSteps(),
                                outcome.scenarioId(),
                                outcome.modelId(),
                                snap.finishReason(),
                                snap.errorCode(),
                                snap.errorMessage());
                    } else {
                        historyService.finishTurn(
                                outcome.tenantId(),
                                outcome.userId(),
                                outcome.sessionId(),
                                snap.content(),
                                null,
                                snap.toolSteps(),
                                outcome.scenarioId(),
                                outcome.modelId(),
                                snap.finishReason(),
                                snap.errorCode(),
                                snap.errorMessage());
                    }
                }));
    }

    @Operation(summary = "会话列表",
            description = "返回当前身份的会话元数据；不要求 X-Session-Id。响应含 historyEnabled。")
    @GetMapping("/sessions")
    public Map<String, Object> listSessions(
            @RequestParam(value = "limit", required = false) Integer limit,
            HttpServletRequest request) {
        AgentOwner owner = agentAuthSupport.resolveOwner(request, properties);
        String tenantId = effectiveTenant(owner.tenantId());
        requireUserId(owner.userId());
        int lim = limit == null ? 0 : limit;
        List<AgentSessionMetaRecord> rows = historyService.listSessions(tenantId, owner.userId(), lim);
        Map<String, ModelConfig> modelsById = loadModelsForSessions(rows);
        Map<String, LlmProvider> providersById = loadProvidersForModels(modelsById);
        List<Map<String, Object>> items = new ArrayList<>();
        for (AgentSessionMetaRecord row : rows) {
            items.add(toSessionItem(row, modelsById, providersById));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("historyEnabled", historyService.isHistoryEnabled());
        body.put("items", items);
        return body;
    }

    @Operation(summary = "会话历史消息",
            description = "按写入顺序返回最近若干条可展示消息；他人或不存在返回 404。")
    @GetMapping("/sessions/{sessionId}/messages")
    public Map<String, Object> listMessages(
            @PathVariable String sessionId,
            @RequestParam(value = "limit", required = false) Integer limit,
            HttpServletRequest request) {
        requireHistoryEnabled();
        AgentOwner owner = agentAuthSupport.resolveOwner(request, properties);
        String tenantId = effectiveTenant(owner.tenantId());
        requireUserId(owner.userId());
        int lim = limit == null ? 0 : limit;
        List<AgentSessionMessageRecord> rows =
                historyService.listMessages(tenantId, owner.userId(), sessionId, lim);
        if (rows == null) {
            throw new VastCortexNotFoundException("session not found");
        }
        List<Map<String, Object>> items = new ArrayList<>();
        int lastIndex = rows.size() - 1;
        for (int i = 0; i < rows.size(); i++) {
            items.add(toMessageItem(rows.get(i), i == lastIndex));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        return body;
    }

    @Operation(summary = "更新会话元数据", description = "支持 pinned 与 title；至少提供一个。重命名不更新 updatedAt。")
    @PatchMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> patchSession(
            @PathVariable String sessionId,
            @RequestBody AgentSessionPatchRequest body,
            HttpServletRequest request) {
        requireHistoryEnabled();
        AgentOwner owner = agentAuthSupport.resolveOwner(request, properties);
        String tenantId = effectiveTenant(owner.tenantId());
        requireUserId(owner.userId());
        if (body == null || (body.getPinned() == null && body.getTitle() == null)) {
            throw new VastCortexBadRequestException("pinned or title is required");
        }
        if (!historyService.existsSession(tenantId, owner.userId(), sessionId)) {
            throw new VastCortexNotFoundException("session not found");
        }
        if (body.getTitle() != null) {
            String title = body.getTitle().trim();
            if (title.isEmpty()) {
                throw new VastCortexBadRequestException("title must not be blank");
            }
            if (title.length() > AgentSessionHistoryConstants.SESSION_TITLE_RENAME_MAX_CHARS) {
                throw new VastCortexBadRequestException(
                        "title exceeds " + AgentSessionHistoryConstants.SESSION_TITLE_RENAME_MAX_CHARS
                                + " characters");
            }
            historyService.updateTitle(tenantId, owner.userId(), sessionId, title);
        }
        if (body.getPinned() != null) {
            try {
                historyService.updatePinned(tenantId, owner.userId(), sessionId, body.getPinned());
            } catch (AgentSessionHistoryService.PinnedLimitExceededException e) {
                throw new VastCortexBadRequestException(PINNED_LIMIT_MESSAGE);
            }
        }
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "删除会话", description = "删除 UI 会话与消息，并清理对应 AgentState。")
    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(
            @PathVariable String sessionId, HttpServletRequest request) {
        requireHistoryEnabled();
        AgentOwner owner = agentAuthSupport.resolveOwner(request, properties);
        String tenantId = effectiveTenant(owner.tenantId());
        requireUserId(owner.userId());
        if (!historyService.deleteSession(tenantId, owner.userId(), sessionId)) {
            throw new VastCortexNotFoundException("session not found");
        }
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "调用 Skill（未实现）",
            description = "鉴权与身份校验通过后返回 501；请使用 POST /sessions。")
    @ApiResponses({
            @ApiResponse(responseCode = "400", description = "缺少身份头"),
            @ApiResponse(responseCode = "501", description = "显式 Skill 调用未实现"),
            @ApiResponse(responseCode = "503", description = "未指定系统对话模型 default"),
    })
    @PostMapping("/skills/calls")
    public ResponseEntity<Map<String, Object>> skillCall(HttpServletRequest request) {
        agentAuthSupport.resolve(request, properties);
        requireActiveModel();
        return notImplemented(SKILL_CALL_MESSAGE);
    }

    private void requireHistoryEnabled() {
        if (!historyService.isHistoryEnabled()) {
            throw new VastCortexHistoryUnavailableException();
        }
    }

    private void requireActiveModel() {
        if (!chatGateway.isEnabled()) {
            throw new VastCortexLLMUnavailableException();
        }
    }

    private String effectiveTenant(String ignoredClientTenantId) {
        return properties.getDefaultTenantId();
    }

    private static void requireUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new VastCortexBadRequestException("userId is required");
        }
    }

    private Map<String, Object> toSessionItem(
            AgentSessionMetaRecord row,
            Map<String, ModelConfig> modelsById,
            Map<String, LlmProvider> providersById) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", row.sessionId());
        item.put("title", row.title());
        item.put("preview", row.preview());
        item.put("updatedAt", row.updatedAtEpochMs());
        if (row.scenarioId() != null && !row.scenarioId().isBlank()) {
            item.put("scenarioId", row.scenarioId());
        }
        if (row.agentId() != null && !row.agentId().isBlank()) {
            item.put("agentId", row.agentId());
        }
        item.put("pinned", row.pinned());
        putBoundModel(item, row.modelId(), modelsById, providersById);
        return item;
    }

    private Map<String, ModelConfig> loadModelsForSessions(List<AgentSessionMetaRecord> rows) {
        Set<String> modelIds = new HashSet<>();
        for (AgentSessionMetaRecord row : rows) {
            String modelId = row.modelId();
            if (modelId != null && !modelId.isBlank()) {
                modelIds.add(modelId);
            }
        }
        Map<String, ModelConfig> byId = new HashMap<>();
        List<ModelConfig> found = modelConfigService.findByIds(modelIds);
        for (ModelConfig cfg : found) {
            if (cfg.getId() != null) {
                byId.put(cfg.getId(), cfg);
            }
        }
        return byId;
    }

    private Map<String, LlmProvider> loadProvidersForModels(Map<String, ModelConfig> modelsById) {
        Set<String> providerIds = new HashSet<>();
        for (ModelConfig cfg : modelsById.values()) {
            String providerId = cfg.getProviderId();
            if (providerId != null && !providerId.isBlank()) {
                providerIds.add(providerId);
            }
        }
        Map<String, LlmProvider> byId = new HashMap<>();
        for (String providerId : providerIds) {
            Optional<LlmProvider> providerOpt = llmProviderService.findById(providerId);
            providerOpt.ifPresent(llmProvider -> byId.put(providerId, llmProvider));
        }
        return byId;
    }

    private void putBoundModel(
            Map<String, Object> item,
            String modelId,
            Map<String, ModelConfig> modelsById,
            Map<String, LlmProvider> providersById) {
        if (modelId == null || modelId.isBlank()) {
            return;
        }
        item.put("modelId", modelId);
        ModelConfig cfg = modelsById.get(modelId);
        if (cfg == null) {
            return;
        }
        if (cfg.getName() != null && !cfg.getName().isBlank()) {
            item.put("modelName", cfg.getName());
        }
        String providerId = cfg.getProviderId();
        if (providerId == null || providerId.isBlank()) {
            return;
        }
        LlmProvider provider = providersById.get(providerId);
        if (provider == null) {
            return;
        }
        String providerName = provider.getName();
        if (providerName != null && !providerName.isBlank()) {
            item.put("providerName", providerName);
        }
    }

    private static Map<String, Object> toMessageItem(
            AgentSessionMessageRecord row, boolean isLatestMessage) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", Long.toString(row.id()));
        item.put("role", row.role());
        item.put("content", row.content() == null ? "" : row.content());
        if (row.thinkingMs() != null) {
            item.put("thinkingMs", row.thinkingMs());
        }
        List<Map<String, Object>> steps = new ArrayList<>();
        if (row.toolSteps() != null) {
            for (AgentToolStepSnapshot step : row.toolSteps()) {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("name", step.name());
                s.put("detail", step.detail() == null ? "" : step.detail());
                s.put("completed", step.completed());
                steps.add(s);
            }
        }
        item.put("toolSteps", steps);
        if (row.scenarioId() != null && !row.scenarioId().isBlank()) {
            item.put("scenarioId", row.scenarioId());
        }
        if (row.modelId() != null && !row.modelId().isBlank()) {
            item.put("modelId", row.modelId());
        }
        item.put("failed", FinishReason.isFailedWireValue(row.finishReason()));
        if (AguiHitlMessageSupport.shouldExposeAwaitingConfirm(
                row.finishReason(), isLatestMessage)) {
            List<Map<String, Object>> pending =
                    AguiHitlMessageSupport.parsePendingConfirms(
                            row.finishReason(), row.errorCode(), row.errorMessage());
            // 无 interrupt 载荷时不露确认条，避免空壳「待确认」
            if (!pending.isEmpty()) {
                item.put("awaitingToolConfirm", true);
                item.put("pendingToolConfirms", pending);
            }
        }
        if (AguiHitlMessageSupport.shouldExposeErrorFields(row.finishReason())) {
            if (row.errorCode() != null && !row.errorCode().isBlank()) {
                item.put("errorCode", row.errorCode());
            }
            if (row.errorMessage() != null && !row.errorMessage().isBlank()) {
                item.put("errorMessage", row.errorMessage());
            }
        }
        return item;
    }

    private Map<String, String> knowledgeHeaders(HttpServletRequest request) {
        Map<String, String> headers = new LinkedHashMap<>();
        Map<String, String> mappings = properties.getKnowledgeFilterHeaders();
        if (mappings != null) {
            for (String headerName : mappings.values()) {
                copyHeader(headers, request, headerName);
            }
        }
        copyGenericFilterHeaders(headers, request);
        return headers;
    }

    private static void copyGenericFilterHeaders(Map<String, String> out, HttpServletRequest request) {
        Enumeration<String> names = request.getHeaderNames();
        if (names == null) {
            return;
        }
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (name == null) {
                continue;
            }
            if (name.toLowerCase(Locale.ROOT).startsWith("x-filter-")) {
                copyHeader(out, request, name);
            }
        }
    }

    private static void copyHeader(Map<String, String> out, HttpServletRequest request, String name) {
        if (name == null || name.isBlank()) {
            return;
        }
        String value = request.getHeader(name);
        if (value != null && !value.isBlank()) {
            out.put(name, value.trim());
        }
    }

    private static ResponseEntity<Map<String, Object>> notImplemented(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", ERROR_NOT_IMPLEMENTED);
        body.put("message", message);
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).body(body);
    }
}
