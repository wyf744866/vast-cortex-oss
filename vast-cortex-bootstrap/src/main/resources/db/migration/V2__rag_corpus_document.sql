-- MANAGED 语料文件台账：解析 / 入库按文件流水线（Yuxi-lite）。
-- 状态取值由应用层校验：UPLOADED / PARSING / PARSED / INDEXING / INDEXED / ERROR_PARSING / ERROR_INDEXING。

CREATE TABLE IF NOT EXISTS vast_cortex.rag_corpus_document (
    id                   BIGSERIAL    NOT NULL,
    corpus_key           VARCHAR(31)  NOT NULL,
    relative_path        VARCHAR(1024) NOT NULL,
    file_size            BIGINT,
    content_hash         VARCHAR(64),
    status               VARCHAR(32)  NOT NULL,
    error_message        TEXT,
    parsed_path          VARCHAR(1024),
    chunk_count          INT,
    active_generation    VARCHAR(64),
    building_generation  VARCHAR(64),
    created_by           VARCHAR(64),
    uploaded_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    parsed_at            TIMESTAMP,
    indexed_at           TIMESTAMP,
    created_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_rag_corpus_document PRIMARY KEY (id),
    CONSTRAINT uk_rag_corpus_document_path UNIQUE (corpus_key, relative_path)
);

CREATE INDEX IF NOT EXISTS idx_rag_corpus_document_status
    ON vast_cortex.rag_corpus_document (corpus_key, status);
