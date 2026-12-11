package cn.com.vastbase.vastcortex.publicapi;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentConstants;
import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.access.agui.AguiHitlMessageSupport;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMessageRecord;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMetaRecord;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexHistoryUnavailableException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyAuditSupport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 对外会话历史：AG-UI / Agent Protocol 协议本身不提供「列会话 / 读消息」HTTP，
 * 由平台侧按 Key + {@code X-End-User-Id} + {@code source} 查询已落库记录。
 * {@code session_id} 为客户端 id（AG-UI {@code threadId} / Protocol {@code task_id}）。
 */
@Tag(name = "Public Session History", description = "对外会话历史查询（AG-UI / Agent Protocol）")
@RestController
@RequestMapping("/api/v1/public/sessions")
public class PublicSessionHistoryController {

    private final AgentSessionHistoryService historyService;

    public PublicSessionHistoryController(AgentSessionHistoryService historyService) {
        this.historyService = historyService;
    }

    @Operation(summary = "列对外会话",
            description = "Bearer vc_…；可选 X-End-User-Id。source 必填：agui / agent_protocol。")
    @GetMapping
    public Map<String, Object> listSessions(
            @RequestParam("source") String source,
            @RequestParam(value = "limit", required = false) Integer limit,
            HttpServletRequest request) {
        requireHistoryEnabled();
        PublicAgentIdentity identity = resolveIdentity(request);
        String resolvedSource = requirePublicSource(source);
        int lim = limit == null ? 0 : limit;
        List<AgentSessionMetaRecord> rows = historyService.listSessionsBySource(
                identity.tenantId(), identity.userId(), resolvedSource, lim);
        List<Map<String, Object>> items = new ArrayList<>(rows.size());
        for (AgentSessionMetaRecord row : rows) {
            items.add(toSessionItem(row));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("historyEnabled", true);
        body.put("source", resolvedSource);
        body.put("items", items);
        return body;
    }

    @Operation(summary = "读对外会话消息",
            description = "按写入顺序返回最近若干条；source 须与会话落库来源一致，否则 404。")
    @GetMapping("/{sessionId}/messages")
    public Map<String, Object> listMessages(
            @PathVariable("sessionId") String sessionId,
            @RequestParam("source") String source,
            @RequestParam(value = "limit", required = false) Integer limit,
            HttpServletRequest request) {
        requireHistoryEnabled();
        PublicAgentIdentity identity = resolveIdentity(request);
        String resolvedSource = requirePublicSource(source);
        int lim = limit == null ? 0 : limit;
        List<AgentSessionMessageRecord> rows = historyService.listMessagesBySource(
                identity.tenantId(), identity.userId(), sessionId, resolvedSource, lim);
        if (rows == null) {
            throw new VastCortexNotFoundException("session not found");
        }
        List<Map<String, Object>> items = new ArrayList<>(rows.size());
        int lastIndex = rows.size() - 1;
        for (int i = 0; i < rows.size(); i++) {
            items.add(toMessageItem(rows.get(i), i == lastIndex));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("source", resolvedSource);
        body.put("items", items);
        return body;
    }

    private void requireHistoryEnabled() {
        if (!historyService.isHistoryEnabled()) {
            throw new VastCortexHistoryUnavailableException();
        }
    }

    private static PublicAgentIdentity resolveIdentity(HttpServletRequest request) {
        String apiKeyId = ApiKeyAuditSupport.apiKeyIdOf(request);
        if (apiKeyId == null) {
            throw new VastCortexBadRequestException("api key id is required");
        }
        String endUser = request.getHeader(PublicAgentConstants.END_USER_ID_HEADER);
        return PublicAgentIdentity.fromApiKey(apiKeyId, endUser);
    }

    private static String requirePublicSource(String source) {
        if (source == null || source.isBlank()) {
            throw new VastCortexBadRequestException("source is required");
        }
        String trimmed = source.trim();
        try {
            return AgentSessionSource.requirePublicSource(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new VastCortexBadRequestException(
                    "source must be agui or agent_protocol");
        }
    }

    private static Map<String, Object> toSessionItem(AgentSessionMetaRecord row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", row.sessionId());
        item.put("title", row.title());
        item.put("preview", row.preview());
        item.put("source", row.source());
        item.put("updatedAt", row.updatedAtEpochMs());
        item.put("createdAt", row.createdAtEpochMs());
        if (row.agentId() != null && !row.agentId().isBlank()) {
            item.put("agentId", row.agentId());
        }
        if (row.modelId() != null && !row.modelId().isBlank()) {
            item.put("modelId", row.modelId());
        }
        return item;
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
        if (row.modelId() != null && !row.modelId().isBlank()) {
            item.put("modelId", row.modelId());
        }
        item.put("failed", FinishReason.isFailedWireValue(row.finishReason()));
        if (AguiHitlMessageSupport.shouldExposeAwaitingConfirm(
                row.finishReason(), isLatestMessage)) {
            List<Map<String, Object>> pending =
                    AguiHitlMessageSupport.parsePendingConfirms(
                            row.finishReason(), row.errorCode(), row.errorMessage());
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
        item.put("createdAt", row.createdAtEpochMs());
        return item;
    }
}
