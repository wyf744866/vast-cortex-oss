package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

/**
 * 系统模型别名的类别。决定别名怎么被使用：
 * <ul>
 *   <li>{@link #CHAT} 经模型网关转发，出现在 {@code GET /v1/models} 与拉取包 {@code models}。
 *       别名由实施自定义，可以有多条。</li>
 *   <li>其余三项是拉取包 {@code inference} 的固定键，连接交回使用方自己调用。
 *       别名必须与类别同名，因此各至多一条。</li>
 * </ul>
 */
public enum SystemModelKind {

    CHAT("chat"),
    EMBEDDING("embedding"),
    RERANK("rerank"),
    OCR("ocr");

    private final String value;

    SystemModelKind(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** 类别是否要求别名与自身同名（即拉取包 inference 的固定键）。 */
    public boolean isInferenceEndpoint() {
        return this != CHAT;
    }

    /** 该类别接受什么目录模型类型。 */
    public ModelType requiredModelType() {
        return switch (this) {
            case CHAT -> ModelType.CHAT;
            case EMBEDDING -> ModelType.EMBEDDING;
            case RERANK -> ModelType.RERANK;
            case OCR -> ModelType.OCR;
        };
    }

    public static SystemModelKind fromValue(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new VastCortexBadRequestException("system model kind is required");
        }
        String normalized = raw.trim().toLowerCase();
        for (SystemModelKind kind : values()) {
            if (kind.value.equals(normalized)) {
                return kind;
            }
        }
        throw new VastCortexBadRequestException("unknown system model kind: " + raw);
    }
}
