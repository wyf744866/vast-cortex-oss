package cn.com.vastbase.vastcortex.common.exception;

public enum VastCortexErrorCode {

    LLM_UNAVAILABLE("LLM service is not available", 503),
    /** 上游可解析的业务拒绝（如 OCR multipart 信封 status!=200）。 */
    LLM_UPSTREAM_REJECTED("Upstream rejected the request", 502),
    HISTORY_UNAVAILABLE("Agent session history is not available", 503),
    /** Docker 沙盒 daemon 不可达、本地缺镜像或容器创建失败。 */
    SANDBOX_UNAVAILABLE("Agent sandbox is not available", 503),
    /** 落库凭证解密失败（密文非法或主密钥不一致）。 */
    CRYPTO_DECRYPT_FAILED("Stored credential decryption failed", 500),
    BAD_REQUEST("Bad request", 400),
    NOT_FOUND("Resource not found", 404),
    CONFLICT("Request conflicts with current state", 409),
    ADMIN_UNAUTHORIZED("Admin credentials or JWT missing or invalid", 401),
    /** 已登录但角色/权限不足（控制台 RBAC）。 */
    FORBIDDEN("Forbidden", 403),
    API_KEY_UNAUTHORIZED("API key missing or invalid", 401),
    TOO_MANY_REQUESTS("Too many requests", 429),

    LLM_CONNECTIVITY_FAILED("LLM connectivity test failed", 422),
    TASK_FAILED("Convert task failed", 500),
    /** 协作式取消（用户停止/会话中断），非失败。 */
    CANCELLED("Operation cancelled", 499),
    /** RAG 非法参数（未知语料等），HTTP 400。 */
    RAG_ERROR("RAG bad request", 400),
    /** 远程知识库上游不可达 / 鉴权失败 / 响应无法解析。 */
    REMOTE_KNOWLEDGE_UPSTREAM("Remote knowledge upstream failed", 502);

    private final String message;
    private final int httpStatus;

    VastCortexErrorCode(String message, int httpStatus) {
        this.message = message;
        this.httpStatus = httpStatus;
    }

    public String getMessage() {
        return message;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
