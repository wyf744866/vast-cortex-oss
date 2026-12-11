package cn.com.vastbase.vastcortex.common.exception;

/**
 * RAG 领域异常：未知语料等参数问题，错误码 {@link VastCortexErrorCode#RAG_ERROR}（HTTP 400）。
 */
public class VastCortexRagException extends VastCortexException {

    public VastCortexRagException(String message) {
        super(VastCortexErrorCode.RAG_ERROR, message);
    }

    public VastCortexRagException(String message, Throwable cause) {
        super(VastCortexErrorCode.RAG_ERROR, message, cause);
    }
}
