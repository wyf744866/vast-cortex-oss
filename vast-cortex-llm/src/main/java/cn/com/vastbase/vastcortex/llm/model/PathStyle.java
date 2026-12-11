package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

/**
 * OpenAI 兼容 endpoint 的路径拼装风格。
 * <p>
 * AUTO：Spring AI 默认，baseUrl 后拼 {@code /v1/...}（末尾已带版本段时例外）；
 * PLAIN：不拼版本段，拼 {@code /chat/completions}、{@code /embeddings} 等；
 * ABSOLUTE：baseUrl 即完整可 POST URL，不再拼接任何标准后缀（控制台「完整端点」）。
 */
public enum PathStyle {

    AUTO,
    PLAIN,
    ABSOLUTE;

    public static PathStyle fromString(String value) {
        if (value == null || value.isBlank()) {
            return AUTO;
        }
        String trimmed = value.trim();
        if (trimmed.equalsIgnoreCase("plain")) {
            return PLAIN;
        }
        if (trimmed.equalsIgnoreCase("absolute")) {
            return ABSOLUTE;
        }
        return AUTO;
    }

    /**
     * API 面严格解析：空值归 AUTO，未知值抛 {@link VastCortexBadRequestException}（400），
     * 避免拼错的风格静默回落 AUTO 后 404 难排查。
     */
    public static PathStyle parseStrict(String value) {
        if (value == null || value.isBlank()) {
            return AUTO;
        }
        return switch (value.trim().toLowerCase()) {
            case "plain" -> PLAIN;
            case "auto" -> AUTO;
            case "absolute" -> ABSOLUTE;
            default -> throw new VastCortexBadRequestException("unsupported pathStyle=" + value);
        };
    }

    public String configValue() {
        return name().toLowerCase();
    }

    public boolean isPlain() {
        return this == PLAIN;
    }

    public boolean isAbsolute() {
        return this == ABSOLUTE;
    }
}
