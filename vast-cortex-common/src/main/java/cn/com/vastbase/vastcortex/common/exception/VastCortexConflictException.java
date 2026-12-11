package cn.com.vastbase.vastcortex.common.exception;

public class VastCortexConflictException extends VastCortexException {

    public VastCortexConflictException(String message) {
        super(VastCortexErrorCode.CONFLICT, message);
    }
}
