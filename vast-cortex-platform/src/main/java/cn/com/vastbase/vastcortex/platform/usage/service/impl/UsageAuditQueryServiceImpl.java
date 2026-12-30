package cn.com.vastbase.vastcortex.platform.usage.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.platform.usage.dto.UsageQuery;
import cn.com.vastbase.vastcortex.platform.usage.entity.AgentRunAudit;
import cn.com.vastbase.vastcortex.platform.usage.entity.GatewayUsageLog;
import cn.com.vastbase.vastcortex.platform.usage.mapper.AgentRunAuditMapper;
import cn.com.vastbase.vastcortex.platform.usage.mapper.GatewayUsageLogMapper;
import cn.com.vastbase.vastcortex.platform.usage.model.UsageAuditConstants;
import cn.com.vastbase.vastcortex.platform.usage.service.UsageAuditQueryService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用量查询：校验时间窗与分页，USER 强制按当前用户过滤 Agent 数据。
 */
@Service
public class UsageAuditQueryServiceImpl implements UsageAuditQueryService {

    private static final TypeReference<List<Map<String, Object>>> TOOL_SUMMARY_TYPE =
            new TypeReference<>() {
            };

    private final GatewayUsageLogMapper gatewayUsageLogMapper;
    private final AgentRunAuditMapper agentRunAuditMapper;
    private final ObjectMapper objectMapper;

    public UsageAuditQueryServiceImpl(
            GatewayUsageLogMapper gatewayUsageLogMapper,
            AgentRunAuditMapper agentRunAuditMapper,
            ObjectMapper objectMapper) {
        this.gatewayUsageLogMapper = gatewayUsageLogMapper;
        this.agentRunAuditMapper = agentRunAuditMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public Map<String, Object> summary(UsageQuery query) {
        UsageQuery normalized = normalize(query, false);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", normalized.getFrom().toString());
        body.put("to", normalized.getTo().toString());
        String scopedUser = normalized.isAdminView() ? null : normalized.getScopedUserId();
        Map<String, Object> agent = toKpi(
                agentRunAuditMapper.summarize(normalized.getFrom(), normalized.getTo(), scopedUser),
                "total_runs",
                "success_runs");
        body.put("agent", agent);
        if (normalized.isAdminView()) {
            Map<String, Object> gateway = toKpi(
                    gatewayUsageLogMapper.summarize(normalized.getFrom(), normalized.getTo()),
                    "total_calls",
                    "success_calls");
            body.put("gateway", gateway);
            body.put("trend", mergeTrend(
                    gatewayUsageLogMapper.trendByDay(normalized.getFrom(), normalized.getTo()),
                    agentRunAuditMapper.trendByDay(normalized.getFrom(), normalized.getTo(), null)));
            Map<String, Object> rankings = new LinkedHashMap<>();
            rankings.put("apiKeys", normalizeRanks(
                    gatewayUsageLogMapper.rankByKey(
                            normalized.getFrom(), normalized.getTo(), UsageAuditConstants.RANKING_LIMIT),
                    "calls",
                    "success_calls"));
            rankings.put("aliases", normalizeRanks(
                    gatewayUsageLogMapper.rankByAlias(
                            normalized.getFrom(), normalized.getTo(), UsageAuditConstants.RANKING_LIMIT),
                    "calls",
                    "success_calls"));
            rankings.put("agents", normalizeRanks(
                    agentRunAuditMapper.rankByAgent(
                            normalized.getFrom(), normalized.getTo(), null, UsageAuditConstants.RANKING_LIMIT),
                    "runs",
                    "success_runs"));
            rankings.put("users", normalizeRanks(
                    agentRunAuditMapper.rankByUser(
                            normalized.getFrom(), normalized.getTo(), UsageAuditConstants.RANKING_LIMIT),
                    "runs",
                    "success_runs"));
            body.put("rankings", rankings);
        } else {
            body.put("gateway", null);
            body.put("trend", mergeTrend(
                    List.of(),
                    agentRunAuditMapper.trendByDay(normalized.getFrom(), normalized.getTo(), scopedUser)));
            Map<String, Object> rankings = new LinkedHashMap<>();
            rankings.put("apiKeys", List.of());
            rankings.put("aliases", List.of());
            rankings.put("agents", normalizeRanks(
                    agentRunAuditMapper.rankByAgent(
                            normalized.getFrom(),
                            normalized.getTo(),
                            scopedUser,
                            UsageAuditConstants.RANKING_LIMIT),
                    "runs",
                    "success_runs"));
            rankings.put("users", List.of());
            body.put("rankings", rankings);
        }
        return body;
    }

    @Override
    public Map<String, Object> listGatewayLogs(UsageQuery query) {
        UsageQuery normalized = normalize(query, true);
        if (normalized.getEndpoint() != null
                && !normalized.getEndpoint().isBlank()
                && !UsageAuditConstants.isKnownEndpoint(normalized.getEndpoint())) {
            throw new VastCortexBadRequestException("endpoint is invalid");
        }
        LambdaQueryWrapper<GatewayUsageLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.ge(GatewayUsageLog::getCreatedAt, normalized.getFrom())
                .le(GatewayUsageLog::getCreatedAt, normalized.getTo());
        if (notBlank(normalized.getApiKeyName())) {
            wrapper.eq(GatewayUsageLog::getApiKeyName, normalized.getApiKeyName().trim());
        }
        if (notBlank(normalized.getRequestedAlias())) {
            wrapper.eq(GatewayUsageLog::getRequestedAlias, normalized.getRequestedAlias().trim());
        }
        if (notBlank(normalized.getEndpoint())) {
            wrapper.eq(GatewayUsageLog::getEndpoint, normalized.getEndpoint().trim());
        }
        if (notBlank(normalized.getStatus())) {
            wrapper.eq(GatewayUsageLog::getStatus, normalized.getStatus().trim());
        }
        long total = gatewayUsageLogMapper.selectCount(wrapper);
        List<Map<String, Object>> items = new ArrayList<>();
        if (total > 0) {
            int offset = (normalized.getPage() - 1) * normalized.getPageSize();
            wrapper.orderByDesc(GatewayUsageLog::getCreatedAt);
            wrapper.last("LIMIT " + normalized.getPageSize() + " OFFSET " + offset);
            List<GatewayUsageLog> records = gatewayUsageLogMapper.selectList(wrapper);
            if (records != null) {
                for (GatewayUsageLog row : records) {
                    items.add(toGatewayItem(row));
                }
            }
        }
        return pageBody(items, total, normalized.getPage(), normalized.getPageSize());
    }

    @Override
    public Map<String, Object> listAgentRuns(UsageQuery query) {
        UsageQuery normalized = normalize(query, true);
        LambdaQueryWrapper<AgentRunAudit> wrapper = new LambdaQueryWrapper<>();
        wrapper.ge(AgentRunAudit::getStartedAt, normalized.getFrom())
                .le(AgentRunAudit::getStartedAt, normalized.getTo());
        if (!normalized.isAdminView()) {
            wrapper.eq(AgentRunAudit::getUserId, normalized.getScopedUserId());
        } else if (notBlank(normalized.getUserId())) {
            wrapper.eq(AgentRunAudit::getUserId, normalized.getUserId().trim());
        }
        if (notBlank(normalized.getSource())) {
            wrapper.eq(AgentRunAudit::getSource, normalized.getSource().trim());
        }
        if (notBlank(normalized.getAgentId())) {
            wrapper.eq(AgentRunAudit::getAgentId, normalized.getAgentId().trim());
        }
        if (normalized.isAdminView() && notBlank(normalized.getApiKeyName())) {
            wrapper.eq(AgentRunAudit::getApiKeyName, normalized.getApiKeyName().trim());
        }
        if (notBlank(normalized.getStatus())) {
            wrapper.eq(AgentRunAudit::getStatus, normalized.getStatus().trim());
        }
        long total = agentRunAuditMapper.selectCount(wrapper);
        List<Map<String, Object>> items = new ArrayList<>();
        if (total > 0) {
            int offset = (normalized.getPage() - 1) * normalized.getPageSize();
            wrapper.orderByDesc(AgentRunAudit::getStartedAt);
            wrapper.last("LIMIT " + normalized.getPageSize() + " OFFSET " + offset);
            List<AgentRunAudit> records = agentRunAuditMapper.selectList(wrapper);
            if (records != null) {
                for (AgentRunAudit row : records) {
                    items.add(toAgentItem(row));
                }
            }
        }
        return pageBody(items, total, normalized.getPage(), normalized.getPageSize());
    }

    private UsageQuery normalize(UsageQuery query, boolean paging) {
        UsageQuery source = query == null ? new UsageQuery() : query;
        Instant to = source.getTo() == null ? Instant.now() : source.getTo();
        Instant from = source.getFrom() == null
                ? to.minus(UsageAuditConstants.DEFAULT_RANGE_DAYS, ChronoUnit.DAYS)
                : source.getFrom();
        if (from.isAfter(to)) {
            throw new VastCortexBadRequestException("from must not be after to");
        }
        if (Duration.between(from, to).toDays() > UsageAuditConstants.MAX_RANGE_DAYS) {
            throw new VastCortexBadRequestException("time range exceeds " + UsageAuditConstants.MAX_RANGE_DAYS + " days");
        }
        source.setFrom(from);
        source.setTo(to);
        if (!source.isAdminView()) {
            if (source.getScopedUserId() == null || source.getScopedUserId().isBlank()) {
                throw new VastCortexBadRequestException("user scope is required");
            }
            source.setUserId(source.getScopedUserId());
        }
        if (paging) {
            int page = source.getPage() == null ? UsageAuditConstants.DEFAULT_PAGE : source.getPage();
            int pageSize = source.getPageSize() == null
                    ? UsageAuditConstants.DEFAULT_PAGE_SIZE
                    : source.getPageSize();
            if (page < 1) {
                throw new VastCortexBadRequestException("page must be >= 1");
            }
            if (pageSize < 1 || pageSize > UsageAuditConstants.MAX_PAGE_SIZE) {
                throw new VastCortexBadRequestException(
                        "pageSize must be between 1 and " + UsageAuditConstants.MAX_PAGE_SIZE);
            }
            source.setPage(page);
            source.setPageSize(pageSize);
        }
        return source;
    }

    private Map<String, Object> toKpi(Map<String, Object> raw, String totalKey, String successKey) {
        Map<String, Object> kpi = new LinkedHashMap<>();
        long total = longValue(raw, totalKey);
        long success = longValue(raw, successKey);
        kpi.put("total", total);
        kpi.put("successRate", total == 0 ? null : (success * 1.0d / total));
        kpi.put("totalTokens", nullableNumber(raw, "total_tokens"));
        kpi.put("avgLatencyMs", nullableNumber(raw, "avg_latency_ms"));
        return kpi;
    }

    private List<Map<String, Object>> mergeTrend(
            List<Map<String, Object>> gatewayTrend, List<Map<String, Object>> agentTrend) {
        Map<String, Map<String, Object>> byDay = new LinkedHashMap<>();
        if (gatewayTrend != null) {
            for (Map<String, Object> row : gatewayTrend) {
                String day = dayKey(row);
                Map<String, Object> item = byDay.computeIfAbsent(day, key -> emptyTrend(key));
                item.put("gatewayCalls", longValue(row, "calls"));
                item.put("gatewayTokens", nullableNumber(row, "total_tokens"));
            }
        }
        if (agentTrend != null) {
            for (Map<String, Object> row : agentTrend) {
                String day = dayKey(row);
                Map<String, Object> item = byDay.computeIfAbsent(day, key -> emptyTrend(key));
                item.put("agentRuns", longValue(row, "runs"));
                item.put("agentTokens", nullableNumber(row, "total_tokens"));
            }
        }
        return new ArrayList<>(byDay.values());
    }

    private static Map<String, Object> emptyTrend(String day) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("day", day);
        item.put("gatewayCalls", 0L);
        item.put("agentRuns", 0L);
        item.put("gatewayTokens", null);
        item.put("agentTokens", null);
        return item;
    }

    private Map<String, Object> toGatewayItem(GatewayUsageLog row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", row.getId() == null ? null : String.valueOf(row.getId()));
        item.put("requestId", row.getRequestId());
        item.put("apiKeyId", row.getApiKeyId());
        item.put("apiKeyName", row.getApiKeyName());
        item.put("endpoint", row.getEndpoint());
        item.put("requestedAlias", row.getRequestedAlias());
        item.put("resolvedProvider", row.getResolvedProvider());
        item.put("resolvedModel", row.getResolvedModel());
        item.put("stream", row.getStream());
        item.put("status", row.getStatus());
        item.put("httpStatus", row.getHttpStatus());
        item.put("errorCode", row.getErrorCode());
        item.put("promptTokens", row.getPromptTokens());
        item.put("completionTokens", row.getCompletionTokens());
        item.put("totalTokens", row.getTotalTokens());
        item.put("latencyMs", row.getLatencyMs());
        item.put("createdAt", row.getCreatedAt() == null ? null : row.getCreatedAt().toString());
        return item;
    }

    private Map<String, Object> toAgentItem(AgentRunAudit row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", row.getId() == null ? null : String.valueOf(row.getId()));
        item.put("runId", row.getRunId());
        item.put("sessionId", row.getSessionId());
        item.put("source", row.getSource());
        item.put("agentId", row.getAgentId());
        item.put("agentName", row.getAgentName());
        item.put("userId", row.getUserId());
        item.put("endUserId", row.getEndUserId());
        item.put("apiKeyName", row.getApiKeyName());
        item.put("sandboxMode", row.getSandboxMode());
        item.put("status", row.getStatus());
        item.put("errorCode", row.getErrorCode());
        item.put("toolCallCount", row.getToolCallCount());
        item.put("toolSummary", parseToolSummary(row.getToolSummary()));
        item.put("promptTokens", row.getPromptTokens());
        item.put("completionTokens", row.getCompletionTokens());
        item.put("totalTokens", row.getTotalTokens());
        item.put("latencyMs", row.getLatencyMs());
        item.put("startedAt", row.getStartedAt() == null ? null : row.getStartedAt().toString());
        item.put("finishedAt", row.getFinishedAt() == null ? null : row.getFinishedAt().toString());
        return item;
    }

    private List<Map<String, Object>> parseToolSummary(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<Map<String, Object>> parsed = objectMapper.readValue(json, TOOL_SUMMARY_TYPE);
            if (parsed == null) {
                return List.of();
            }
            return parsed;
        } catch (Exception e) {
            return List.of();
        }
    }

    private static Map<String, Object> pageBody(
            List<Map<String, Object>> items, long total, int page, int pageSize) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        body.put("total", total);
        body.put("page", page);
        body.put("pageSize", pageSize);
        return body;
    }

    private List<Map<String, Object>> normalizeRanks(
            List<Map<String, Object>> rows, String totalKey, String successKey) {
        List<Map<String, Object>> source = nullSafeList(rows);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : source) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", first(row, "name"));
            Object resolved = first(row, "resolved_model");
            if (resolved != null) {
                item.put("resolvedModel", resolved);
            }
            Object agentId = first(row, "agent_id");
            if (agentId != null) {
                item.put("agentId", agentId);
            }
            long total = longValue(row, totalKey);
            long success = longValue(row, successKey);
            item.put("calls", total);
            item.put("runs", total);
            item.put("successRate", total == 0 ? null : (success * 1.0d / total));
            item.put("totalTokens", nullableNumber(row, "total_tokens"));
            item.put("avgLatencyMs", nullableNumber(row, "avg_latency_ms"));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> nullSafeList(List<Map<String, Object>> rows) {
        if (rows == null) {
            return List.of();
        }
        return rows;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String dayKey(Map<String, Object> row) {
        Object day = first(row, "bucket_day");
        if (day == null) {
            day = first(row, "day");
        }
        return day == null ? "" : String.valueOf(day);
    }

    private static long longValue(Map<String, Object> raw, String key) {
        Object value = first(raw, key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        return 0L;
    }

    private static Object nullableNumber(Map<String, Object> raw, String key) {
        Object value = first(raw, key);
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        if (value instanceof Number number) {
            return number;
        }
        return null;
    }

    private static Object first(Map<String, Object> raw, String key) {
        if (raw == null) {
            return null;
        }
        if (raw.containsKey(key)) {
            return raw.get(key);
        }
        String upper = key.toUpperCase();
        if (raw.containsKey(upper)) {
            return raw.get(upper);
        }
        String camel = toCamel(key);
        return raw.get(camel);
    }

    private static String toCamel(String key) {
        StringBuilder builder = new StringBuilder();
        boolean upper = false;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c == '_') {
                upper = true;
                continue;
            }
            builder.append(upper ? Character.toUpperCase(c) : c);
            upper = false;
        }
        return builder.toString();
    }
}
