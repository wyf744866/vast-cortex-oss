package cn.com.vastbase.vastcortex.common.exception;

/** 网关或其它入口触发的限流。 */
public class VastCortexTooManyRequestsException extends VastCortexException {

    public VastCortexTooManyRequestsException(String message) {
        super(VastCortexErrorCode.TOO_MANY_REQUESTS, message);
    }
}
