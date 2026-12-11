package cn.com.vastbase.vastcortex.llm.gateway.proxy;

/**
 * HTTP 对话网关备选策略：连接失败（由调用方捕获）、上游 5xx 与 429 换下一条。
 * 其它 4xx（400/401/403 等）原样透传。
 * 429 纳入 failover 后，用进程内冷却替代旧「透传以免放大上游压力」的理由。
 */
public final class GatewayFailoverPolicy {

    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    private static final int HTTP_SERVER_ERROR = 500;

    private GatewayFailoverPolicy() {
    }

    public static boolean shouldFailover(int statusCode) {
        return statusCode == HTTP_TOO_MANY_REQUESTS || statusCode >= HTTP_SERVER_ERROR;
    }
}
