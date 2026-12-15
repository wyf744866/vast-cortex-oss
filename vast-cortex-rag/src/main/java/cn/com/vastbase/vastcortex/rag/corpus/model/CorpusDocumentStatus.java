package cn.com.vastbase.vastcortex.rag.corpus.model;

import java.util.List;

/**
 * MANAGED 语料文件台账状态。
 */
public enum CorpusDocumentStatus {

    /** 已落盘，未解析。 */
    UPLOADED,

    /** 解析中（含排队）。 */
    PARSING,

    /** 已解析，有解析产物，未入库或已撤销入库。 */
    PARSED,

    /** 入库中（含排队）。 */
    INDEXING,

    /** 已入库，向量可检索。 */
    INDEXED,

    /** 解析失败。 */
    ERROR_PARSING,

    /** 入库失败（旧代次若存在仍可检索）。 */
    ERROR_INDEXING;

    /** 首次/失败重试解析的可抢占来源状态。 */
    public static final List<CorpusDocumentStatus> PARSE_FROM =
            List.of(UPLOADED, ERROR_PARSING);

    /** 重新解析的可抢占来源状态（含解析失败，与「解析」对齐）。 */
    public static final List<CorpusDocumentStatus> REPARSE_FROM =
            List.of(PARSED, INDEXED, ERROR_INDEXING, ERROR_PARSING);

    /** 单文件入库 / 全部重新入库的可抢占来源状态。 */
    public static final List<CorpusDocumentStatus> INDEX_FROM =
            List.of(PARSED, ERROR_INDEXING, INDEXED);
}
