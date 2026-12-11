package cn.com.vastbase.vastcortex.agent.access;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

/**
 * 对外 Agent 接入可调常量（便于后续转配置）。
 */
public final class PublicAgentConstants {

    /** 业务 Key 租户前缀：{@code key-{apiKeyId}}。 */
    public static final String TENANT_ID_PREFIX = "key-";

    /** 终端用户请求头。 */
    public static final String END_USER_ID_HEADER = "X-End-User-Id";

    /** 缺省终端用户 id。 */
    public static final String DEFAULT_END_USER_ID = "default";

    /**
     * {@code X-End-User-Id} 长度上限，与 {@code vc_agent_session.user_id VARCHAR(128)} 对齐。
     */
    public static final int END_USER_ID_MAX_LENGTH = 128;

    /**
     * 客户端会话 id（AG-UI {@code threadId} / Agent Protocol {@code task_id}）长度上限。
     * 须为 {@code tenant__clientId} 组合后仍能落进 AgentState session 键（255）。
     */
    public static final int CLIENT_SESSION_ID_MAX_LENGTH = 128;

    /** AG-UI 单轮模型执行超时。 */
    public static final long AGUI_RUN_TIMEOUT_MS = 900_000L;

    /** AG-UI SSE 空闲超时（毫秒），与控制台会话同量级。 */
    public static final long AGUI_SSE_IDLE_TIMEOUT_MS = 60_000L;

    /** AG-UI SSE keepalive 间隔（毫秒）；配合空闲续期，避免绝对墙钟掐断。 */
    public static final long AGUI_SSE_KEEPALIVE_INTERVAL_MS = 15_000L;

    /** AG-UI SSE keepalive 单次写出超时（毫秒）。 */
    public static final long AGUI_SSE_KEEPALIVE_SEND_TIMEOUT_MS = 10_000L;

    /** AG-UI SSE keepalive 写出线程池大小。 */
    public static final int AGUI_SSE_KEEPALIVE_WRITE_POOL_SIZE = 8;

    /**
     * Agent Protocol {@code wait} 缺省超时（秒）；{@code timeout_seconds} 缺省或非法时使用。
     */
    public static final long PROTOCOL_WAIT_TIMEOUT_DEFAULT_SECONDS = 120L;

    /** Agent Protocol {@code wait} 超时上限（毫秒）。 */
    public static final long PROTOCOL_WAIT_TIMEOUT_MAX_MS = 300_000L;

    private PublicAgentConstants() {
    }

    /**
     * 拒 JSON / SSE 显著字符：控制符、{@code "}、{@code \}。
     * 避免出站 threadId 文本替换失配或破坏 SSE 帧。
     */
    public static void requireSafeClientSessionId(String field, String value) {
        if (value == null || value.isBlank()) {
            throw new VastCortexBadRequestException(field + " is required");
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7F || c == '"' || c == '\\') {
                throw new VastCortexBadRequestException(
                        field + " contains illegal characters");
            }
        }
    }
}
