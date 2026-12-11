package cn.com.vastbase.vastcortex.agent.session.history.model;

/**
 * {@code vc_agent_session.source} 取值。控制台列表只展示 {@link #CONSOLE}；
 * 对外历史查询只接受 {@link #AGUI} / {@link #AGENT_PROTOCOL}。
 */
public final class AgentSessionSource {

    public static final String CONSOLE = "console";
    public static final String AGUI = "agui";
    public static final String AGENT_PROTOCOL = "agent_protocol";

    private AgentSessionSource() {
    }

    public static boolean isKnown(String source) {
        if (source == null || source.isBlank()) {
            return false;
        }
        return CONSOLE.equals(source)
                || AGUI.equals(source)
                || AGENT_PROTOCOL.equals(source);
    }

    /** 对外协议落库来源（不含控制台）。 */
    public static boolean isPublicSource(String source) {
        return AGUI.equals(source) || AGENT_PROTOCOL.equals(source);
    }

    public static String requireKnown(String source) {
        if (!isKnown(source)) {
            throw new IllegalArgumentException("unknown agent session source: " + source);
        }
        return source;
    }

    public static String requirePublicSource(String source) {
        if (!isPublicSource(source)) {
            throw new IllegalArgumentException("unknown public agent session source: " + source);
        }
        return source;
    }
}
