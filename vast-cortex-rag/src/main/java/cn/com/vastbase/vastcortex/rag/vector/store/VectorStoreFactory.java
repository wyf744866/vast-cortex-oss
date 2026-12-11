package cn.com.vastbase.vastcortex.rag.vector.store;

import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.config.RagProperties.VectorBackend;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 向量表 DDL 与 {@link VectorStore} 构造的唯一入口，供 MANAGED 建表与 BUNDLED ingest 共用。
 */
@Component
public class VectorStoreFactory {

    private static final Logger log = LoggerFactory.getLogger(VectorStoreFactory.class);

    /** 与 {@link VectorStoreJdbcHelper} 列契约一致的 schema。 */
    public static final String VECTOR_SCHEMA = "vast_cortex";

    /** 维度探针文本：与 EmbeddingModelHandler.verify 一致，只为量 length。 */
    private static final String DIMENSION_PROBE_TEXT = "ping";

    private final RagProperties properties;
    private final VectorStoreJdbcHelper jdbcHelper;
    private final TransactionTemplate transactionTemplate;

    public VectorStoreFactory(RagProperties properties, VectorStoreJdbcHelper jdbcHelper) {
        this.properties = properties;
        this.jdbcHelper = jdbcHelper;
        this.transactionTemplate = new TransactionTemplate(
                new DataSourceTransactionManager(jdbcHelper.dataSource()));
    }

    /**
     * 优先用 runtime 已探针维度；缺失则现场 embed 一次量 length（用于 DDL vector(N)）。
     */
    public int resolveEmbeddingDimensions(EmbeddingRuntime emb) {
        return resolveEmbeddingDimensions(emb, null);
    }

    /**
     * @param logContext 非空时写入探针维度日志（语料 key 等）
     */
    public int resolveEmbeddingDimensions(EmbeddingRuntime emb, String logContext) {
        Integer dim = emb.dimensions();
        if (dim != null && dim > 0) {
            return dim;
        }
        float[] vector = emb.embeddingModel().embed(DIMENSION_PROBE_TEXT);
        if (vector.length == 0) {
            throw new IllegalStateException("embedding probe returned empty vector for model " + emb.name());
        }
        if (logContext != null && !logContext.isBlank()) {
            log.info("[{}] probed embedding dimensions={} for model_name={}",
                    logContext, vector.length, emb.name());
        }
        return vector.length;
    }

    /**
     * 构建向量存储并执行 {@code afterPropertiesSet()} 初始化 schema（建表 / 索引）。
     */
    public VectorStore createStore(EmbeddingModel embeddingModel, String tableName, int dimensions) {
        VectorBackend backend = properties.getVector().getBackend();
        if (backend == null) {
            throw new IllegalStateException(
                    "vast-cortex.rag.vector.backend is required (pgvector|vastbase); missing configuration");
        }
        return switch (backend) {
            case PGVECTOR -> {
                PgVectorStore store = PgVectorStore.builder(jdbcHelper.jdbcTemplate(), embeddingModel)
                        .schemaName(VECTOR_SCHEMA)
                        .vectorTableName(tableName)
                        .dimensions(dimensions)
                        .removeExistingVectorStoreTable(false)
                        .initializeSchema(true)
                        .build();
                store.afterPropertiesSet();
                yield store;
            }
            case VASTBASE -> {
                VastbaseVectorStore store = new VastbaseVectorStore(
                        jdbcHelper.jdbcTemplate(),
                        transactionTemplate,
                        embeddingModel,
                        VECTOR_SCHEMA,
                        tableName,
                        dimensions);
                store.afterPropertiesSet();
                yield store;
            }
        };
    }
}
