package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

/**
 * OCR 上游调用方式（与 chat/embedding/rerank 的 {@link PathStyle} 无关）。
 * <p>
 * OPENAI：OpenAI / vLLM 兼容多模态，兼容根拼 {@code /v1/chat/completions}；
 * MULTIPART：厂商表单上传，baseUrl 为完整 invoke URL。
 */
public enum OcrStyle {

    OPENAI,
    MULTIPART;

    /** 表单文件字段缺省名。 */
    public static final String DEFAULT_MULTIPART_FIELD = "file";

    /**
     * 宽松解析：空 → null（由调用方决定；{@link ModelConfig#resolveOcrStyle()} 对 null 默认 openai）。
     */
    public static OcrStyle fromString(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.equalsIgnoreCase("multipart")) {
            return MULTIPART;
        }
        if (trimmed.equalsIgnoreCase("openai")) {
            return OPENAI;
        }
        return null;
    }

    /**
     * API 面严格解析：空 → null；未知值 400。
     */
    public static OcrStyle parseStrict(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value.trim().toLowerCase()) {
            case "openai" -> OPENAI;
            case "multipart" -> MULTIPART;
            default -> throw new VastCortexBadRequestException("unsupported ocrStyle=" + value);
        };
    }

    public String configValue() {
        return name().toLowerCase();
    }

    public boolean isOpenai() {
        return this == OPENAI;
    }

    public boolean isMultipart() {
        return this == MULTIPART;
    }
}
