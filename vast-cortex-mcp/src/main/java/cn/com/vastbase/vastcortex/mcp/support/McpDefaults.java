package cn.com.vastbase.vastcortex.mcp.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

public final class McpDefaults {

    public static final String PROTOCOL_HTTP = "http";
    public static final String PROTOCOL_SSE = "sse";
    public static final String PROTOCOL_STDIO = "stdio";
    public static final String STATUS_ENABLED = "enabled";
    public static final String STATUS_DISABLED = "disabled";
    public static final int DEFAULT_TIMEOUT_SECONDS = 60;
    public static final int DESCRIPTION_MAX_CHARS = 512;

    private static final String TRANSPORT_REJECTED = "mcp transport must be http or sse";
    private static final String DESCRIPTION_TOO_LONG = "mcp description must be at most "
            + DESCRIPTION_MAX_CHARS + " characters";

    private McpDefaults() {
    }

    public static String protocolOrDefault(String protocol) {
        if (protocol == null || protocol.isBlank()) {
            return PROTOCOL_HTTP;
        }
        String normalized = protocol.trim();
        if (PROTOCOL_STDIO.equalsIgnoreCase(normalized)) {
            throw new VastCortexBadRequestException(TRANSPORT_REJECTED);
        }
        if (!PROTOCOL_HTTP.equals(normalized) && !PROTOCOL_SSE.equals(normalized)) {
            throw new VastCortexBadRequestException(TRANSPORT_REJECTED);
        }
        return normalized;
    }

    public static String statusOrDefault(String status) {
        if (status == null || status.isBlank()) {
            return STATUS_ENABLED;
        }
        String normalized = status.trim();
        if (!STATUS_ENABLED.equals(normalized) && !STATUS_DISABLED.equals(normalized)) {
            throw new VastCortexBadRequestException("mcp status must be enabled or disabled");
        }
        return normalized;
    }

    public static int timeoutOrDefault(Integer timeout) {
        if (timeout == null || timeout <= 0) {
            return DEFAULT_TIMEOUT_SECONDS;
        }
        return timeout;
    }

    public static boolean isEnabledStatus(String status) {
        return STATUS_ENABLED.equals(status);
    }

    /** 空串落库为 null；超长拒绝。 */
    public static String descriptionOrNull(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String trimmed = description.trim();
        if (trimmed.length() > DESCRIPTION_MAX_CHARS) {
            throw new VastCortexBadRequestException(DESCRIPTION_TOO_LONG);
        }
        return trimmed;
    }
}
