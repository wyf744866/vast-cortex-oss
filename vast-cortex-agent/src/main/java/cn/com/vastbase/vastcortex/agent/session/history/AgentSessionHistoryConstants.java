package cn.com.vastbase.vastcortex.agent.session.history;

/**
 * 控制台会话展示层默认可调参数。
 * 保留量三项默认值经 {@code vast-cortex.agent.session-history.*} / 环境变量覆盖；取值为 {@code 0} 时表示不限制。
 */
public final class AgentSessionHistoryConstants {

    /** 自动生成标题最大字符数（与前端 SESSION_TITLE_MAX_CHARS 对齐）。 */
    public static final int SESSION_TITLE_MAX_CHARS = 28;

    /** 手工重命名标题上限。 */
    public static final int SESSION_TITLE_RENAME_MAX_CHARS = 64;

    /** 自动生成 preview 最大字符数（与前端 SESSION_PREVIEW_MAX_CHARS 对齐）。 */
    public static final int SESSION_PREVIEW_MAX_CHARS = 36;

    public static final int SESSION_LIST_DEFAULT_LIMIT = 200;
    public static final int SESSION_LIST_MAX_LIMIT = 500;

    public static final int MESSAGE_LIST_DEFAULT_LIMIT = 500;
    public static final int MESSAGE_LIST_MAX_LIMIT = 1000;

    public static final int MESSAGE_CONTENT_MAX_CHARS = 65_536;
    public static final int MESSAGE_TOOL_STEPS_MAX_COUNT = 64;

    /**
     * 每用户会话保留上限默认值；运行时见 {@code vast-cortex.agent.session-history.retention-max-per-user}。
     * 0 = 不限制。
     */
    public static final int SESSION_RETENTION_MAX_PER_USER = 500;

    /**
     * 每用户置顶上限默认值；运行时见 {@code vast-cortex.agent.session-history.pinned-max-per-user}。
     * 0 = 不限制。
     */
    public static final int SESSION_PINNED_MAX_PER_USER = 50;

    /**
     * 每会话消息保留上限默认值；运行时见
     * {@code vast-cortex.agent.session-history.message-retention-max-per-session}。
     * 0 = 不限制。与 MESSAGE_LIST_MAX_LIMIT 有意对齐。
     */
    public static final int MESSAGE_RETENTION_MAX_PER_SESSION = 1000;

    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";

    private AgentSessionHistoryConstants() {
    }
}
