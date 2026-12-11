package cn.com.vastbase.vastcortex.common.exception;

/** 无数据源或历史能力关闭时，历史查询/更新/删除返回 503。 */
public class VastCortexHistoryUnavailableException extends VastCortexException {

    public VastCortexHistoryUnavailableException() {
        super(VastCortexErrorCode.HISTORY_UNAVAILABLE);
    }

    public VastCortexHistoryUnavailableException(String message) {
        super(VastCortexErrorCode.HISTORY_UNAVAILABLE, message);
    }
}
