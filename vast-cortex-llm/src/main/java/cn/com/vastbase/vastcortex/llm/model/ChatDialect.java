package cn.com.vastbase.vastcortex.llm.model;

/**
 * OpenAI 兼容口上的 chat 方言（决定 AgentScope Formatter）。
 * 有效值来自内置供应商模板或自定义缺省 {@link #OPENAI}；不以供应商行主键充当枚举。
 */
public final class ChatDialect {

    public static final String OPENAI = "openai";
    public static final String DEEPSEEK = "deepseek";
    public static final String GLM = "glm";
    public static final String KIMI = "kimi";
    public static final String MINIMAX = "minimax";

    private ChatDialect() {
    }

    /**
     * 空白回落 {@link #OPENAI}；否则 trim + lower-case。
     */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return OPENAI;
        }
        return raw.trim().toLowerCase();
    }
}
