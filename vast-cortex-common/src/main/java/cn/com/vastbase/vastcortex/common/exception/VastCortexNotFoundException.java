package cn.com.vastbase.vastcortex.common.exception;

public class VastCortexNotFoundException extends VastCortexException {

    public VastCortexNotFoundException() {
        super(VastCortexErrorCode.NOT_FOUND);
    }

    public VastCortexNotFoundException(String message) {
        super(VastCortexErrorCode.NOT_FOUND, message);
    }
}
