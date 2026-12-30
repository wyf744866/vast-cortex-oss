package cn.com.vastbase.vastcortex.platform.usage.model;

/**
 * 用量审计枚举与查询上限。
 */
public final class UsageAuditConstants {

    /** 网关端点：对话补全。 */
    public static final String ENDPOINT_CHAT = "chat";
    /** 网关端点：向量。 */
    public static final String ENDPOINT_EMBEDDINGS = "embeddings";
    /** 网关端点：重排。 */
    public static final String ENDPOINT_RERANK = "rerank";
    /** 网关端点：OCR（含 {@code /ocr} 与 {@code /ocr/v1/chat/completions}）。 */
    public static final String ENDPOINT_OCR = "ocr";

    /** 网关调用成功。 */
    public static final String STATUS_SUCCESS = "SUCCESS";
    /** 网关调用失败（含 4xx/5xx、上游失败、流中断）。 */
    public static final String STATUS_FAILED = "FAILED";

    /** Agent Run 正常结束或 HITL 待确认。 */
    public static final String RUN_COMPLETED = "COMPLETED";
    /** Agent Run 失败。 */
    public static final String RUN_FAILED = "FAILED";
    /** Agent Run 取消或客户端断开。 */
    public static final String RUN_CANCELED = "CANCELED";

    /** 控制台 Agent Run。 */
    public static final String SOURCE_CONSOLE = "console";
    /** 对外 AG-UI Run。 */
    public static final String SOURCE_AGUI = "agui";
    /** 对外 Agent Protocol Run。 */
    public static final String SOURCE_AGENT_PROTOCOL = "agent_protocol";

    /** 测一测固定沙盒模式。 */
    public static final String SANDBOX_LOCAL = "LOCAL";
    /** Docker 沙盒。 */
    public static final String SANDBOX_DOCKER = "DOCKER";

    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    public static final int DEFAULT_RANGE_DAYS = 7;
    public static final int MAX_RANGE_DAYS = 90;

    public static final int RETENTION_DELETE_BATCH = 500;
    public static final int RANKING_LIMIT = 10;

    private UsageAuditConstants() {
    }

    public static boolean isKnownEndpoint(String endpoint) {
        return ENDPOINT_CHAT.equals(endpoint)
                || ENDPOINT_EMBEDDINGS.equals(endpoint)
                || ENDPOINT_RERANK.equals(endpoint)
                || ENDPOINT_OCR.equals(endpoint);
    }
}
