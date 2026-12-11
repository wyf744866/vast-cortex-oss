package cn.com.vastbase.vastcortex.common.exception;

public class VastCortexLLMUnavailableException extends VastCortexException {

    public VastCortexLLMUnavailableException() {
        super(VastCortexErrorCode.LLM_UNAVAILABLE);
    }

    public VastCortexLLMUnavailableException(String message) {
        super(VastCortexErrorCode.LLM_UNAVAILABLE, message);
    }

    public VastCortexLLMUnavailableException(String message, Throwable cause) {
        super(VastCortexErrorCode.LLM_UNAVAILABLE, message, cause);
    }
}
