package cn.com.vastbase.vastcortex.llm.gateway.chat;

/**
 * 一次调用选用哪条 chat 模型。{@code null}/空 = 跟随系统别名 {@code default}。
 */
public record ChatModelSelection(String modelId) {

    public static final ChatModelSelection SYSTEM_DEFAULT = new ChatModelSelection(null);

    /** 当前选用的目录模型不可用时的提示（不静默回落 default）。 */
    public static final String SESSION_BOUND_UNAVAILABLE_MESSAGE =
            "当前选用的模型已不可用，请更换其他模型";

    public boolean isSystemDefault() {
        return modelId == null || modelId.isBlank();
    }
}
