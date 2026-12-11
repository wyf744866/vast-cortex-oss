package cn.com.vastbase.vastcortex.rag.api;

/**
 * 检索命中来源（admin 试搜与降级可观测）。
 */
public enum RetrievalSource {
    VECTOR,
    EXACT,
    MIXED,
    NONE
}
