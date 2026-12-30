package cn.com.vastbase.vastcortex.agent.usage;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 公开 API Key 调用的审计 {@code run_id} 按 Key 与终端用户隔离，并保证不超过列长 128。
 */
public final class AgentRunAuditIds {

    /** 与 {@code vc_agent_run_audit.run_id VARCHAR(128)} 对齐。 */
    public static final int RUN_ID_MAX_LENGTH = 128;

    private static final String SEPARATOR = "__";

    private AgentRunAuditIds() {
    }

    /**
     * 控制台 Run 保持原 id；公开调用写成 {@code apiKeyId__endUserId__clientRunId}，
     * 超长则保留 Key 前缀并附摘要。缺省终端用户时省略中间段。
     */
    public static String forPublicCall(String apiKeyId, String clientRunId) {
        return forPublicCall(apiKeyId, null, clientRunId);
    }

    /**
     * 公开调用按 Key 与终端用户隔离 {@code run_id}，避免同一 Key 下不同终端用户撞车。
     */
    public static String forPublicCall(String apiKeyId, String endUserId, String clientRunId) {
        if (clientRunId == null || clientRunId.isBlank()) {
            return clientRunId;
        }
        String client = clientRunId.trim();
        if (apiKeyId == null || apiKeyId.isBlank()) {
            return trimToMax(client);
        }
        String owner = apiKeyId.trim();
        String raw = owner + SEPARATOR + client;
        if (endUserId != null && !endUserId.isBlank()) {
            raw = owner + SEPARATOR + endUserId.trim() + SEPARATOR + client;
        }
        if (raw.length() <= RUN_ID_MAX_LENGTH) {
            return raw;
        }
        String digest = sha256Hex(raw);
        int prefixBudget = RUN_ID_MAX_LENGTH - SEPARATOR.length() - digest.length();
        String prefix = owner.length() <= prefixBudget ? owner : owner.substring(0, Math.max(1, prefixBudget));
        String composed = prefix + SEPARATOR + digest;
        return trimToMax(composed);
    }

    private static String trimToMax(String value) {
        if (value.length() <= RUN_ID_MAX_LENGTH) {
            return value;
        }
        return value.substring(0, RUN_ID_MAX_LENGTH);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
