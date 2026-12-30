package cn.com.vastbase.vastcortex.agent.usage;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 放入 {@link io.agentscope.core.agent.RuntimeContext} 的本轮审计上下文。
 */
public class AgentRunAuditContext {

    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_CANCELED = "CANCELED";

    private String runId;
    private String sessionId;
    private String source;
    private String agentId;
    private String agentName;
    private String userId;
    private String endUserId;
    private String apiKeyId;
    private String apiKeyName;
    private String sandboxMode;
    private Instant startedAt = Instant.now();
    private String turnId = UUID.randomUUID().toString();
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private boolean usageSeen;
    private final Map<String, int[]> tools = new LinkedHashMap<>();
    private final Set<String> countedToolCallIds = new LinkedHashSet<>();
    private final AtomicBoolean submitted = new AtomicBoolean(false);
    private volatile boolean awaitingConfirm;

    public void addUsage(Integer prompt, Integer completion, Integer total) {
        if (prompt == null && completion == null && total == null) {
            return;
        }
        usageSeen = true;
        promptTokens = add(promptTokens, prompt);
        completionTokens = add(completionTokens, completion);
        totalTokens = add(totalTokens, total);
    }

    public void addTool(String name, boolean success) {
        addTool(null, name, success);
    }

    /**
     * 按工具调用 id 去重后累计成败。{@code onActing} 与 {@code onAgent} 可能看到同一事件。
     *
     * @return 本次是否计入
     */
    public synchronized boolean addTool(String toolCallId, String name, boolean success) {
        if (name == null || name.isBlank()) {
            return false;
        }
        if (toolCallId != null && !toolCallId.isBlank() && !countedToolCallIds.add(toolCallId.trim())) {
            return false;
        }
        int[] counts = tools.computeIfAbsent(name.trim(), key -> new int[2]);
        if (success) {
            counts[0]++;
        } else {
            counts[1]++;
        }
        return true;
    }

    public synchronized int toolCallCount() {
        int total = 0;
        for (int[] counts : tools.values()) {
            total += counts[0] + counts[1];
        }
        return total;
    }

    public synchronized String toolSummaryJson() {
        StringBuilder builder = new StringBuilder();
        builder.append('[');
        boolean first = true;
        for (Map.Entry<String, int[]> entry : tools.entrySet()) {
            if (!first) {
                builder.append(',');
            }
            first = false;
            builder.append("{\"name\":\"")
                    .append(escape(entry.getKey()))
                    .append("\",\"success\":")
                    .append(entry.getValue()[0])
                    .append(",\"failure\":")
                    .append(entry.getValue()[1])
                    .append('}');
        }
        builder.append(']');
        return builder.toString();
    }

    public boolean markSubmitted() {
        return submitted.compareAndSet(false, true);
    }

    public Integer promptTokensOrNull() {
        return usageSeen ? promptTokens : null;
    }

    public Integer completionTokensOrNull() {
        return usageSeen ? completionTokens : null;
    }

    public Integer totalTokensOrNull() {
        return usageSeen ? totalTokens : null;
    }

    private static Integer add(Integer current, Integer delta) {
        if (delta == null) {
            return current;
        }
        if (current == null) {
            return delta;
        }
        return current + delta;
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public String getRunId() {
        return runId;
    }

    public void setRunId(String runId) {
        this.runId = runId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getAgentName() {
        return agentName;
    }

    public void setAgentName(String agentName) {
        this.agentName = agentName;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getEndUserId() {
        return endUserId;
    }

    public void setEndUserId(String endUserId) {
        this.endUserId = endUserId;
    }

    public String getApiKeyId() {
        return apiKeyId;
    }

    public void setApiKeyId(String apiKeyId) {
        this.apiKeyId = apiKeyId;
    }

    public String getApiKeyName() {
        return apiKeyName;
    }

    public void setApiKeyName(String apiKeyName) {
        this.apiKeyName = apiKeyName;
    }

    public String getSandboxMode() {
        return sandboxMode;
    }

    public void setSandboxMode(String sandboxMode) {
        this.sandboxMode = sandboxMode;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public String getTurnId() {
        return turnId;
    }

    public void setTurnId(String turnId) {
        this.turnId = turnId;
    }

    public boolean isAwaitingConfirm() {
        return awaitingConfirm;
    }

    public void setAwaitingConfirm(boolean awaitingConfirm) {
        this.awaitingConfirm = awaitingConfirm;
    }
}
