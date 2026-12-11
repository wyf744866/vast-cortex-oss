package cn.com.vastbase.vastcortex.agent.session.sse;

/**
 * Agent 会话可调参数（类常量，便于后续 {@code @Value} 配置化）。
 */
public final class AgentSessionConstants {

    /** 单次 POST /sessions 请求体 message 最大长度（字符）。 */
    public static final int SESSION_MESSAGE_MAX_CHARS = 32_768;

    /** 单次 POST /sessions 请求体 runId 最大长度（字符）。 */
    public static final int SESSION_RUN_ID_MAX_CHARS = 128;

    /** 单次请求携带的 AG-UI messages 条数上限。 */
    public static final int SESSION_MESSAGES_MAX_COUNT = 64;

    /** 单次请求携带的 AG-UI resume 项上限。 */
    public static final int SESSION_RESUME_MAX_COUNT = 64;

    /**
     * 迁移期：旧 confirmResults 字段仍可反序列化，超限校验用；非空即 400。
     */
    public static final int SESSION_CONFIRM_RESULTS_MAX_COUNT = 64;

    /** 工具输出截断上限（字符）；见 {@code AgentProperties.Sse}。 */
    public static final int SSE_TOOL_OUTPUT_MAX_CHARS = 2_000;

    /**
     * SSE 空闲超时（毫秒）。每次成功写出后按已过时间再续这么久。
     * 心跳 {@link #SSE_KEEPALIVE_INTERVAL_MS} 为 15 秒，约四次没有成功写出就断开。
     */
    public static final long SSE_EMITTER_TIMEOUT_MS = 60_000L;

    /**
     * SSE 心跳间隔（毫秒）。长工具调用期间无业务事件时，靠心跳写探测客户端断连。
     */
    public static final long SSE_KEEPALIVE_INTERVAL_MS = 15_000L;

    /**
     * 心跳写出线程数。{@code emitter.send} 阻塞时每个 stalled 客户端占 1 条；
     * 过小会拖死健康会话的空闲续期（空闲窗口仅 {@link #SSE_EMITTER_TIMEOUT_MS}）。
     */
    public static final int SSE_KEEPALIVE_WRITE_POOL_SIZE = 16;

    /**
     * 单次心跳写出上限（毫秒）。超时则中断该写并收口会话，避免 worker 被永久占住。
     * 须小于 {@link #SSE_EMITTER_TIMEOUT_MS}。
     */
    public static final long SSE_KEEPALIVE_SEND_TIMEOUT_MS = 10_000L;

    /** 单轮对话墙钟上限（毫秒）。从建连起算，不随心跳或正文写出续期。 */
    public static final long SSE_TURN_TIMEOUT_MS = 900_000L;

    /**
     * HITL interrupt 落库用：{@code finish_reason=asking} 时 {@code error_code} 固定为此值，
     * {@code error_message} 存 pending confirms JSON（消息 API 译出，不当失败文案）。
     */
    public static final String HITL_INTERRUPT_ERROR_CODE = "agui_interrupt";

    private AgentSessionConstants() {
    }
}
