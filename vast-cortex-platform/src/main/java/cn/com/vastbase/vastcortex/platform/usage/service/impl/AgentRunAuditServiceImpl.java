package cn.com.vastbase.vastcortex.platform.usage.service.impl;

import cn.com.vastbase.vastcortex.platform.usage.dto.AgentRunAuditWriteRequest;
import cn.com.vastbase.vastcortex.platform.usage.entity.AgentRunAudit;
import cn.com.vastbase.vastcortex.platform.usage.mapper.AgentRunAuditMapper;
import cn.com.vastbase.vastcortex.platform.usage.model.UsageAuditConstants;
import cn.com.vastbase.vastcortex.platform.usage.service.AgentRunAuditService;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageAuditExecutors;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent Run 审计写入：按 {@code run_id} upsert。跨 owner 拒绝覆盖；HITL resume 合并累计字段。
 */
@Service
public class AgentRunAuditServiceImpl implements AgentRunAuditService {

    private static final Logger logger = LoggerFactory.getLogger(AgentRunAuditServiceImpl.class);
    private static final String KEY_PLAIN_PREFIX = "vc_";
    private static final int STRIPE_COUNT = 64;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final AgentRunAuditMapper mapper;
    private final UsageAuditExecutors executors;
    private final Object[] stripes = new Object[STRIPE_COUNT];

    public AgentRunAuditServiceImpl(AgentRunAuditMapper mapper, UsageAuditExecutors executors) {
        this.mapper = mapper;
        this.executors = executors;
        for (int i = 0; i < STRIPE_COUNT; i++) {
            stripes[i] = new Object();
        }
    }

    @Override
    public void recordAsync(AgentRunAuditWriteRequest request) {
        if (request == null || request.getRunId() == null || request.getRunId().isBlank()) {
            return;
        }
        AgentRunAuditWriteRequest copy = copyOf(request);
        executors.execute(() -> persistQuietly(copy));
    }

    @Override
    public void record(AgentRunAuditWriteRequest request) {
        if (request == null || request.getRunId() == null || request.getRunId().isBlank()) {
            return;
        }
        persistQuietly(copyOf(request));
    }

    private void persistQuietly(AgentRunAuditWriteRequest request) {
        try {
            persist(request);
        } catch (RuntimeException e) {
            logger.warn("agent run audit persist failed, runId={}", request.getRunId(), e);
        }
    }

    private void persist(AgentRunAuditWriteRequest request) {
        String runId = request.getRunId().trim();
        synchronized (stripe(runId)) {
            persistLocked(request, runId);
        }
    }

    private void persistLocked(AgentRunAuditWriteRequest request, String runId) {
        Instant now = Instant.now();
        AgentRunAudit existing = findByRunId(runId);
        if (existing == null) {
            try {
                AgentRunAudit inserted = toRow(request, now, now);
                rememberTurnContribution(inserted, request);
                mapper.insert(inserted);
                return;
            } catch (DuplicateKeyException e) {
                existing = findByRunId(runId);
                if (existing == null) {
                    throw e;
                }
            }
        }
        if (!sameOwner(existing, request)) {
            logger.warn(
                    "agent run audit owner mismatch, skip overwrite, runId={}, existingKey={}, incomingKey={}",
                    runId,
                    existing.getApiKeyId(),
                    request.getApiKeyId());
            return;
        }
        if (isStaleWrite(existing, request)) {
            logger.warn("agent run audit stale write skipped, runId={}", runId);
            return;
        }
        AgentRunAudit merged = merge(existing, request, now);
        mapper.updateById(merged);
    }

    private AgentRunAudit findByRunId(String runId) {
        return mapper.selectOne(new LambdaQueryWrapper<AgentRunAudit>()
                .eq(AgentRunAudit::getRunId, runId)
                .last("LIMIT 1"));
    }

    private AgentRunAudit merge(AgentRunAudit existing, AgentRunAuditWriteRequest request, Instant now) {
        AgentRunAudit incoming = toRow(request, existing.getCreatedAt(), now);
        incoming.setId(existing.getId());
        Instant started = earlier(existing.getStartedAt(), incoming.getStartedAt());
        incoming.setStartedAt(started);
        boolean sameTurn = isSameTurn(existing, request);
        boolean newTurn = !sameTurn && isNewTurn(existing, request);
        boolean lateEarlierTurn = !sameTurn && isLateEarlierTurn(existing, request);
        if (sameTurn) {
            applySameTurnSnapshot(existing, incoming, request);
        } else if (newTurn) {
            addTurnSnapshot(existing, incoming);
            rememberTurnContribution(incoming, request);
        } else if (lateEarlierTurn) {
            addTurnSnapshot(existing, incoming);
            incoming.setStatus(existing.getStatus());
            incoming.setErrorCode(existing.getErrorCode());
            incoming.setFinishedAt(existing.getFinishedAt());
            copyTurnContribution(existing, incoming);
        } else if (isEmptySnapshot(incoming)) {
            copyCumulative(existing, incoming);
            copyTurnContribution(existing, incoming);
        } else {
            rememberTurnContribution(incoming, request);
        }
        if (started != null && incoming.getFinishedAt() != null) {
            long latency = Math.max(0L, incoming.getFinishedAt().toEpochMilli() - started.toEpochMilli());
            incoming.setLatencyMs((int) Math.min(Integer.MAX_VALUE, latency));
        }
        return incoming;
    }

    private static void addTurnSnapshot(AgentRunAudit existing, AgentRunAudit incoming) {
        incoming.setToolSummary(mergeToolSummary(existing.getToolSummary(), incoming.getToolSummary()));
        incoming.setToolCallCount(sum(existing.getToolCallCount(), incoming.getToolCallCount()));
        incoming.setPromptTokens(addTokens(existing.getPromptTokens(), incoming.getPromptTokens()));
        incoming.setCompletionTokens(addTokens(existing.getCompletionTokens(), incoming.getCompletionTokens()));
        incoming.setTotalTokens(addTokens(existing.getTotalTokens(), incoming.getTotalTokens()));
    }

    private static boolean isLateEarlierTurn(AgentRunAudit existing, AgentRunAuditWriteRequest request) {
        Instant incomingStart = request.getStartedAt();
        Instant existingTurnStart = existing.getTurnStartedAt() != null
                ? existing.getTurnStartedAt()
                : existing.getStartedAt();
        if (incomingStart == null || existingTurnStart == null || !isBeforeMillis(incomingStart, existingTurnStart)) {
            return false;
        }
        return existing.getStartedAt() != null && isAfterMillis(existing.getStartedAt(), incomingStart);
    }

    private static boolean isSameTurn(AgentRunAudit existing, AgentRunAuditWriteRequest request) {
        String existingTurn = blankToNull(existing.getTurnId());
        String incomingTurn = blankToNull(request.getTurnId());
        if (existingTurn != null && incomingTurn != null) {
            return existingTurn.equals(incomingTurn);
        }
        return existing.getTurnStartedAt() != null
                && request.getStartedAt() != null
                && sameMillis(existing.getTurnStartedAt(), request.getStartedAt());
    }

    private static boolean isNewTurn(AgentRunAudit existing, AgentRunAuditWriteRequest request) {
        Instant incomingStart = request.getStartedAt();
        Instant existingTurnStart = existing.getTurnStartedAt() != null
                ? existing.getTurnStartedAt()
                : existing.getStartedAt();
        if (incomingStart != null && existingTurnStart != null && isAfterMillis(incomingStart, existingTurnStart)) {
            return true;
        }
        if (existing.getFinishedAt() == null || incomingStart == null) {
            return false;
        }
        return isAfterMillis(incomingStart, existing.getFinishedAt());
    }

    private static void applySameTurnSnapshot(
            AgentRunAudit existing, AgentRunAudit incoming, AgentRunAuditWriteRequest request) {
        if (isEmptySnapshot(incoming)) {
            copyCumulative(existing, incoming);
            copyTurnContribution(existing, incoming);
            return;
        }
        int priorTools = Math.max(0, sum(existing.getToolCallCount(), 0) - sum(existing.getTurnToolCallCount(), 0));
        incoming.setToolCallCount(priorTools + sum(incoming.getToolCallCount(), 0));
        incoming.setToolSummary(mergeToolSummary(
                subtractToolSummary(existing.getToolSummary(), existing.getTurnToolSummary()),
                incoming.getToolSummary()));
        incoming.setPromptTokens(replaceTurnTokens(
                existing.getPromptTokens(), existing.getTurnPromptTokens(), incoming.getPromptTokens()));
        incoming.setCompletionTokens(replaceTurnTokens(
                existing.getCompletionTokens(), existing.getTurnCompletionTokens(), incoming.getCompletionTokens()));
        incoming.setTotalTokens(replaceTurnTokens(
                existing.getTotalTokens(), existing.getTurnTotalTokens(), incoming.getTotalTokens()));
        rememberTurnContribution(incoming, request);
    }

    private static void copyCumulative(AgentRunAudit existing, AgentRunAudit incoming) {
        incoming.setToolSummary(existing.getToolSummary());
        incoming.setToolCallCount(existing.getToolCallCount());
        incoming.setPromptTokens(existing.getPromptTokens());
        incoming.setCompletionTokens(existing.getCompletionTokens());
        incoming.setTotalTokens(existing.getTotalTokens());
    }

    private static void copyTurnContribution(AgentRunAudit existing, AgentRunAudit incoming) {
        incoming.setTurnId(existing.getTurnId());
        incoming.setTurnStartedAt(existing.getTurnStartedAt());
        incoming.setTurnToolCallCount(existing.getTurnToolCallCount());
        incoming.setTurnToolSummary(existing.getTurnToolSummary());
        incoming.setTurnPromptTokens(existing.getTurnPromptTokens());
        incoming.setTurnCompletionTokens(existing.getTurnCompletionTokens());
        incoming.setTurnTotalTokens(existing.getTurnTotalTokens());
    }

    private static void rememberTurnContribution(AgentRunAudit row, AgentRunAuditWriteRequest request) {
        row.setTurnId(trimTo(request.getTurnId(), 64));
        row.setTurnStartedAt(request.getStartedAt());
        Integer toolCount = request.getToolCallCount();
        row.setTurnToolCallCount(toolCount == null ? 0 : toolCount);
        row.setTurnToolSummary(sanitizeToolSummary(request.getToolSummary()));
        row.setTurnPromptTokens(nullIfAllMissing(request.getPromptTokens(), request));
        row.setTurnCompletionTokens(nullIfAllMissing(request.getCompletionTokens(), request));
        row.setTurnTotalTokens(nullIfAllMissing(request.getTotalTokens(), request));
    }

    private static Integer replaceTurnTokens(Integer cumulative, Integer previousTurn, Integer incomingTurn) {
        Integer prior = subtractTokens(cumulative, previousTurn);
        return addTokens(prior, incomingTurn);
    }

    private static Integer subtractTokens(Integer cumulative, Integer turn) {
        if (cumulative == null) {
            return null;
        }
        if (turn == null) {
            return cumulative;
        }
        return Math.max(0, cumulative - turn);
    }

    private static boolean isEmptySnapshot(AgentRunAudit incoming) {
        int tools = incoming.getToolCallCount() == null ? 0 : incoming.getToolCallCount();
        boolean noTools = tools == 0 && (incoming.getToolSummary() == null || "[]".equals(incoming.getToolSummary()));
        boolean noTokens = incoming.getPromptTokens() == null
                && incoming.getCompletionTokens() == null
                && incoming.getTotalTokens() == null;
        return noTools && noTokens;
    }

    private static boolean isStaleWrite(AgentRunAudit existing, AgentRunAuditWriteRequest request) {
        if (isSameTurn(existing, request)) {
            if (existing.getFinishedAt() == null || request.getFinishedAt() == null) {
                return false;
            }
            return isBeforeMillis(request.getFinishedAt(), existing.getFinishedAt())
                    && isEmptySnapshot(toSnapshot(request));
        }
        Instant incomingStart = request.getStartedAt();
        Instant existingTurnStart = existing.getTurnStartedAt() != null
                ? existing.getTurnStartedAt()
                : existing.getStartedAt();
        if (incomingStart != null && existingTurnStart != null && isBeforeMillis(incomingStart, existingTurnStart)) {
            return existing.getStartedAt() == null || !isAfterMillis(existing.getStartedAt(), incomingStart);
        }
        if (existing.getFinishedAt() == null || request.getFinishedAt() == null) {
            return false;
        }
        return isBeforeMillis(request.getFinishedAt(), existing.getFinishedAt());
    }

    private static boolean sameMillis(Instant left, Instant right) {
        return left.toEpochMilli() == right.toEpochMilli();
    }

    private static boolean isAfterMillis(Instant left, Instant right) {
        return left.toEpochMilli() > right.toEpochMilli();
    }

    private static boolean isBeforeMillis(Instant left, Instant right) {
        return left.toEpochMilli() < right.toEpochMilli();
    }

    private static AgentRunAudit toSnapshot(AgentRunAuditWriteRequest request) {
        AgentRunAudit snapshot = new AgentRunAudit();
        snapshot.setToolCallCount(request.getToolCallCount());
        snapshot.setToolSummary(sanitizeToolSummary(request.getToolSummary()));
        snapshot.setPromptTokens(request.getPromptTokens());
        snapshot.setCompletionTokens(request.getCompletionTokens());
        snapshot.setTotalTokens(request.getTotalTokens());
        return snapshot;
    }

    private static boolean sameOwner(AgentRunAudit existing, AgentRunAuditWriteRequest request) {
        String existingSource = blankToNull(existing.getSource());
        String incomingSource = blankToNull(request.getSource());
        if (existingSource == null || incomingSource == null || !existingSource.equals(incomingSource)) {
            return false;
        }
        if (UsageAuditConstants.SOURCE_CONSOLE.equals(existingSource)) {
            return requiredEquals(existing.getUserId(), request.getUserId());
        }
        if (UsageAuditConstants.SOURCE_AGUI.equals(existingSource)
                || UsageAuditConstants.SOURCE_AGENT_PROTOCOL.equals(existingSource)) {
            return requiredEquals(existing.getApiKeyId(), request.getApiKeyId())
                    && requiredEquals(existing.getEndUserId(), request.getEndUserId());
        }
        return false;
    }

    private static boolean requiredEquals(String left, String right) {
        String a = blankToNull(left);
        String b = blankToNull(right);
        return a != null && a.equals(b);
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private Object stripe(String runId) {
        int index = Math.floorMod(runId.hashCode(), STRIPE_COUNT);
        return stripes[index];
    }

    private static AgentRunAudit toRow(AgentRunAuditWriteRequest request, Instant createdAt, Instant now) {
        AgentRunAudit row = new AgentRunAudit();
        row.setRunId(trimTo(request.getRunId(), 128));
        row.setSessionId(trimTo(request.getSessionId(), 128));
        row.setSource(trimTo(request.getSource(), 16));
        row.setAgentId(trimTo(request.getAgentId(), 64));
        row.setAgentName(trimTo(request.getAgentName(), 128));
        row.setUserId(trimTo(request.getUserId(), 64));
        row.setEndUserId(trimTo(request.getEndUserId(), 128));
        row.setApiKeyId(trimTo(request.getApiKeyId(), 64));
        row.setApiKeyName(sanitizeKeyName(request.getApiKeyName()));
        row.setSandboxMode(trimTo(request.getSandboxMode(), 16));
        String status = request.getStatus();
        if (!UsageAuditConstants.RUN_COMPLETED.equals(status)
                && !UsageAuditConstants.RUN_FAILED.equals(status)
                && !UsageAuditConstants.RUN_CANCELED.equals(status)) {
            status = UsageAuditConstants.RUN_FAILED;
        }
        row.setStatus(status);
        row.setErrorCode(trimTo(request.getErrorCode(), 64));
        Integer toolCount = request.getToolCallCount();
        row.setToolCallCount(toolCount == null ? 0 : toolCount);
        row.setToolSummary(sanitizeToolSummary(request.getToolSummary()));
        row.setPromptTokens(nullIfAllMissing(request.getPromptTokens(), request));
        row.setCompletionTokens(nullIfAllMissing(request.getCompletionTokens(), request));
        row.setTotalTokens(nullIfAllMissing(request.getTotalTokens(), request));
        row.setLatencyMs(request.getLatencyMs());
        row.setStartedAt(request.getStartedAt());
        row.setFinishedAt(request.getFinishedAt() == null ? now : request.getFinishedAt());
        row.setTurnId(trimTo(request.getTurnId(), 64));
        row.setTurnStartedAt(request.getStartedAt());
        row.setCreatedAt(createdAt);
        row.setUpdatedAt(now);
        return row;
    }

    private static Integer nullIfAllMissing(Integer value, AgentRunAuditWriteRequest request) {
        if (request.getPromptTokens() == null
                && request.getCompletionTokens() == null
                && request.getTotalTokens() == null) {
            return null;
        }
        return value;
    }

    static String sanitizeToolSummary(String summary) {
        if (summary == null || summary.isBlank()) {
            return "[]";
        }
        try {
            JsonNode root = JSON.readTree(summary);
            if (root == null || !root.isArray()) {
                return "[]";
            }
            ArrayNode cleaned = JSON.createArrayNode();
            for (JsonNode item : root) {
                if (item == null || !item.isObject()) {
                    continue;
                }
                String name = text(item.get("name"));
                if (name == null) {
                    continue;
                }
                ObjectNode row = JSON.createObjectNode();
                row.put("name", name);
                row.put("success", intValue(item.get("success")));
                row.put("failure", intValue(item.get("failure")));
                cleaned.add(row);
            }
            return JSON.writeValueAsString(cleaned);
        } catch (Exception e) {
            return "[]";
        }
    }

    private static String mergeToolSummary(String left, String right) {
        Map<String, int[]> merged = new LinkedHashMap<>();
        addSummary(merged, left);
        addSummary(merged, right);
        ArrayNode array = JSON.createArrayNode();
        for (Map.Entry<String, int[]> entry : merged.entrySet()) {
            ObjectNode row = JSON.createObjectNode();
            row.put("name", entry.getKey());
            row.put("success", entry.getValue()[0]);
            row.put("failure", entry.getValue()[1]);
            array.add(row);
        }
        try {
            return JSON.writeValueAsString(array);
        } catch (Exception e) {
            return sanitizeToolSummary(right);
        }
    }

    private static void addSummary(Map<String, int[]> merged, String summary) {
        String cleaned = sanitizeToolSummary(summary);
        try {
            JsonNode root = JSON.readTree(cleaned);
            if (root == null || !root.isArray()) {
                return;
            }
            for (JsonNode item : root) {
                String name = text(item.get("name"));
                if (name == null) {
                    continue;
                }
                int[] counts = merged.computeIfAbsent(name, key -> new int[2]);
                counts[0] += intValue(item.get("success"));
                counts[1] += intValue(item.get("failure"));
            }
        } catch (Exception ignored) {
            // 已消毒的摘要解析失败时跳过该侧
        }
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText();
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static int intValue(JsonNode node) {
        if (node == null || !node.isNumber()) {
            return 0;
        }
        return Math.max(0, node.asInt());
    }

    private static Integer addTokens(Integer left, Integer right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left + right;
    }

    private static int sum(Integer left, Integer right) {
        return (left == null ? 0 : left) + (right == null ? 0 : right);
    }

    private static Instant earlier(Instant left, Instant right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isBefore(right) ? left : right;
    }

    private static String sanitizeKeyName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String trimmed = name.trim();
        if (trimmed.startsWith(KEY_PLAIN_PREFIX)) {
            return null;
        }
        return trimTo(trimmed, 128);
    }

    private static String trimTo(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() <= max) {
            return trimmed;
        }
        return trimmed.substring(0, max);
    }

    private static AgentRunAuditWriteRequest copyOf(AgentRunAuditWriteRequest source) {
        AgentRunAuditWriteRequest copy = new AgentRunAuditWriteRequest();
        copy.setRunId(source.getRunId());
        copy.setSessionId(source.getSessionId());
        copy.setSource(source.getSource());
        copy.setAgentId(source.getAgentId());
        copy.setAgentName(source.getAgentName());
        copy.setUserId(source.getUserId());
        copy.setEndUserId(source.getEndUserId());
        copy.setApiKeyId(source.getApiKeyId());
        copy.setApiKeyName(source.getApiKeyName());
        copy.setSandboxMode(source.getSandboxMode());
        copy.setStatus(source.getStatus());
        copy.setErrorCode(source.getErrorCode());
        copy.setToolCallCount(source.getToolCallCount());
        copy.setToolSummary(source.getToolSummary());
        copy.setPromptTokens(source.getPromptTokens());
        copy.setCompletionTokens(source.getCompletionTokens());
        copy.setTotalTokens(source.getTotalTokens());
        copy.setLatencyMs(source.getLatencyMs());
        copy.setStartedAt(source.getStartedAt());
        copy.setFinishedAt(source.getFinishedAt());
        copy.setTurnId(source.getTurnId());
        return copy;
    }

    private static String subtractToolSummary(String cumulative, String turn) {
        Map<String, int[]> remaining = new LinkedHashMap<>();
        addSummary(remaining, cumulative);
        Map<String, int[]> remove = new LinkedHashMap<>();
        addSummary(remove, turn);
        for (Map.Entry<String, int[]> entry : remove.entrySet()) {
            int[] current = remaining.get(entry.getKey());
            if (current == null) {
                continue;
            }
            current[0] = Math.max(0, current[0] - entry.getValue()[0]);
            current[1] = Math.max(0, current[1] - entry.getValue()[1]);
            if (current[0] == 0 && current[1] == 0) {
                remaining.remove(entry.getKey());
            }
        }
        ArrayNode array = JSON.createArrayNode();
        for (Map.Entry<String, int[]> entry : remaining.entrySet()) {
            ObjectNode row = JSON.createObjectNode();
            row.put("name", entry.getKey());
            row.put("success", entry.getValue()[0]);
            row.put("failure", entry.getValue()[1]);
            array.add(row);
        }
        try {
            return JSON.writeValueAsString(array);
        } catch (Exception e) {
            return "[]";
        }
    }
}
