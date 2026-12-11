package cn.com.vastbase.vastcortex.common.exception;

/**
 * 协作式取消标记：转换/LLM 调用因停止请求（dispose + 线程中断）中止时抛出。
 * <p>
 * 各层捕获后凭 {@code instanceof} 判定取消，不再依赖异常消息或类名子串匹配，
 * 避免无关错误（如上游返回文案恰含 "cancelled"）被误判为用户取消。
 * <p>
 * 注意：直接继承 {@link VastCortexException} 而非 {@link VastCortexTaskException}，
 * 以控制继承层次（S110：Throwable 体系自带 4 层）。
 */
public class VastCortexCancelledException extends VastCortexException {

    public static final String CANCELLED_MESSAGE = "cancelled";

    public VastCortexCancelledException(String operation) {
        super(VastCortexErrorCode.CANCELLED, operation + " " + CANCELLED_MESSAGE);
    }
}
