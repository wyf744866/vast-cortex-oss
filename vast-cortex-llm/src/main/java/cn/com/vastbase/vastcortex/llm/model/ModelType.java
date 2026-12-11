package cn.com.vastbase.vastcortex.llm.model;

/**
 * 模型类型。经 {@link cn.com.vastbase.vastcortex.llm.handler.ModelTypeHandler} 插件分派。
 * chat / embedding 进入 {@link cn.com.vastbase.vastcortex.llm.registry.ModelRegistry}；
 * rerank / ocr 只登记连接，本进程不构建运行时。
 */
public enum ModelType {

    CHAT,
    EMBEDDING,
    RERANK,
    OCR;

    public static ModelType fromString(String value) {
        if (value == null || value.isBlank()) {
            return CHAT;
        }
        return switch (value.trim().toLowerCase()) {
            case "embedding" -> EMBEDDING;
            case "rerank" -> RERANK;
            case "ocr" -> OCR;
            default -> CHAT;
        };
    }

    public String configValue() {
        return name().toLowerCase();
    }

    public boolean isChat() {
        return this == CHAT;
    }

    /** 小海灵自己调用的推理连接。只登记并经系统模型别名指定，不在本进程构建运行时。 */
    public boolean isConnectionOnly() {
        return this == RERANK || this == OCR;
    }
}
