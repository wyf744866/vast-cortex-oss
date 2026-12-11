package cn.com.vastbase.vastcortex.rag.vector.model;

/**
 * 向量索引生命周期状态。
 */
public enum VectorIndexStatus {
    EMPTY,
    BUILDING,
    READY,
    DEGRADED,
    FAILED;

    /**
     * 解析库内 status 字符串：null/空白 → {@link #EMPTY}；无法识别 → {@link #FAILED}。
     */
    public static VectorIndexStatus fromPersisted(String raw) {
        if (raw == null || raw.isBlank()) {
            return EMPTY;
        }
        try {
            return valueOf(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return FAILED;
        }
    }
}
