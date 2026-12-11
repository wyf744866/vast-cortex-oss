package cn.com.vastbase.vastcortex.common.exception;

public class VastCortexException extends RuntimeException {

    private final VastCortexErrorCode errorCode;

    public VastCortexException(VastCortexErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public VastCortexException(VastCortexErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public VastCortexException(VastCortexErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public VastCortexErrorCode getErrorCode() {
        return errorCode;
    }
}
