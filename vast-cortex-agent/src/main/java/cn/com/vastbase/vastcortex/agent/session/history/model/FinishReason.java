package cn.com.vastbase.vastcortex.agent.session.history.model;

/**
 * SSE 流终止原因，映射到消息表 {@code finish_reason}。
 */
public enum FinishReason {
    DONE("done"),
    /** AG-UI interrupt：待用户确认工具；非失败。 */
    ASKING("asking"),
    ERROR("error"),
    ABORTED("aborted"),
    TIMEOUT("timeout");

    private final String wireValue;

    FinishReason(String wireValue) {
        this.wireValue = wireValue;
    }

    public String wireValue() {
        return wireValue;
    }

    /**
     * 历史恢复是否展示失败态（工具步骤「已中断」、msg-failed 内联提示）。
     * {@link #DONE} 成功；{@link #ASKING} 待确认；其余为未正常完成。
     */
    public boolean isFailed() {
        return this != DONE && this != ASKING;
    }

    /** 是否为 HITL 待确认终态。 */
    public boolean isAwaitingConfirm() {
        return this == ASKING;
    }

    public static boolean isAwaitingConfirmWireValue(String wireValue) {
        FinishReason reason = fromWireValue(wireValue);
        return reason != null && reason.isAwaitingConfirm();
    }

    /**
     * 按落库的 wire 值解析；未知或空视为未失败（兼容旧数据）。
     */
    public static boolean isFailedWireValue(String wireValue) {
        FinishReason reason = fromWireValue(wireValue);
        if (reason == null) {
            return false;
        }
        return reason.isFailed();
    }

    public static FinishReason fromWireValue(String wireValue) {
        if (wireValue == null || wireValue.isBlank()) {
            return null;
        }
        String trimmed = wireValue.trim();
        for (FinishReason reason : values()) {
            if (reason.wireValue.equals(trimmed)) {
                return reason;
            }
        }
        return null;
    }
}
