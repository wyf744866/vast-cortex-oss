package cn.com.vastbase.vastcortex.common.utils;

/**
 * 文本截断：静默截断（日志/摘要）与带标记截断（塞回 LLM 的预览）。
 */
public final class TextTruncate {

    private static final String TRUNCATED_MARK = "...(truncated)";

    private TextTruncate() {
    }

    /** 超过 {@code maxChars} 时静默截断，不追加标记。 */
    public static String silent(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (maxChars <= 0 || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars);
    }

    /** 超过 {@code maxChars} 时截断并追加 {@code ...(truncated)}。 */
    public static String withMark(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (maxChars <= 0 || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars) + TRUNCATED_MARK;
    }
}
