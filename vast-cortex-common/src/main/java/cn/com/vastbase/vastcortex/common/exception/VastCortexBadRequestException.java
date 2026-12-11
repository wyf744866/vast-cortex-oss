package cn.com.vastbase.vastcortex.common.exception;

public class VastCortexBadRequestException extends VastCortexException {

    public VastCortexBadRequestException() {
        super(VastCortexErrorCode.BAD_REQUEST);
    }

    public VastCortexBadRequestException(String message) {
        super(VastCortexErrorCode.BAD_REQUEST, message);
    }
}
