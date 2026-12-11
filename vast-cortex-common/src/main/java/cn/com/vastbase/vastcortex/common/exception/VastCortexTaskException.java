package cn.com.vastbase.vastcortex.common.exception;

/**
 * 转换任务执行失败（超时、中断或非预期 cause）。
 */
public class VastCortexTaskException extends VastCortexException {

    public VastCortexTaskException(String message) {
        super(VastCortexErrorCode.TASK_FAILED, message);
    }

    public VastCortexTaskException(String message, Throwable cause) {
        super(VastCortexErrorCode.TASK_FAILED, message, cause);
    }
}
