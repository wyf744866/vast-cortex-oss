package cn.com.vastbase.vastcortex.common.exception;

/** Docker 沙盒运行时不可用（daemon 不可达、本地缺镜像或容器创建失败）。 */
public class VastCortexSandboxUnavailableException extends VastCortexException {

    public VastCortexSandboxUnavailableException() {
        super(VastCortexErrorCode.SANDBOX_UNAVAILABLE);
    }

    public VastCortexSandboxUnavailableException(String message) {
        super(VastCortexErrorCode.SANDBOX_UNAVAILABLE, message);
    }

    public VastCortexSandboxUnavailableException(String message, Throwable cause) {
        super(VastCortexErrorCode.SANDBOX_UNAVAILABLE, message, cause);
    }
}
