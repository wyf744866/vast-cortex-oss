package cn.com.vastbase.vastcortex.agent.access;

import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

import java.util.Objects;

/**
 * 对外调用身份：租户由业务 Key 决定，终端用户来自 {@code X-End-User-Id}。
 */
public record PublicAgentIdentity(String apiKeyId, String tenantId, String userId) {

    public PublicAgentIdentity {
        Objects.requireNonNull(apiKeyId, "apiKeyId");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(userId, "userId");
    }

    /**
     * @param apiKeyId       已鉴权的业务 Key id（来自 {@code ApiKeyAuditSupport}）
     * @param endUserIdHeader {@code X-End-User-Id} 原始值，可空
     */
    public static PublicAgentIdentity fromApiKey(String apiKeyId, String endUserIdHeader) {
        if (apiKeyId == null || apiKeyId.isBlank()) {
            throw new VastCortexBadRequestException("api key id is required");
        }
        String trimmedKey = apiKeyId.trim();
        String tenantId = PublicAgentConstants.TENANT_ID_PREFIX + trimmedKey;
        rejectSeparator("tenantId", tenantId);
        String userId = resolveEndUserId(endUserIdHeader);
        return new PublicAgentIdentity(trimmedKey, tenantId, userId);
    }

    static String resolveEndUserId(String raw) {
        if (raw == null || raw.isBlank()) {
            return PublicAgentConstants.DEFAULT_END_USER_ID;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > PublicAgentConstants.END_USER_ID_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "X-End-User-Id exceeds " + PublicAgentConstants.END_USER_ID_MAX_LENGTH
                            + " characters");
        }
        rejectSeparator("X-End-User-Id", trimmed);
        return trimmed;
    }

    private static void rejectSeparator(String field, String value) {
        if (value.contains(RuntimeContextAssembler.SESSION_KEY_SEPARATOR)) {
            throw new VastCortexBadRequestException(
                    field + " must not contain separator '"
                            + RuntimeContextAssembler.SESSION_KEY_SEPARATOR + "'");
        }
    }
}
