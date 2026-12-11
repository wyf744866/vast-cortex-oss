package cn.com.vastbase.vastcortex.rag.corpus.model;

/**
 * 切块策略类型：决定 {@code CorpusIngestPipeline} 如何读盘、切块、写 metadata。
 * BUNDLED 库使用专用策略以保持现网召回质量；MANAGED 默认 {@link #GENERIC_TOKEN}。
 */
public enum ChunkPolicyType {
    RULE_HEADING,
    MANUAL_PDF_STRUCTURE,
    GENERIC_TOKEN;

    public static ChunkPolicyType fromPersisted(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("chunk policy type is required");
        }
        return ChunkPolicyType.valueOf(raw.trim().toUpperCase());
    }
}
