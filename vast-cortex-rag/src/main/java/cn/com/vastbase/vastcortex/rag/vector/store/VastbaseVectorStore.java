package cn.com.vastbase.vastcortex.rag.vector.store;

import cn.com.vastbase.vastcortex.common.exception.VastCortexRagException;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.BatchingStrategy;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.embedding.TokenCountBatchingStrategy;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.lang.NonNull;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Vastbase 引擎级向量存储：{@code floatvector} + {@code graph_index}，不依赖 {@code com.pgvector}。
 * <p>
 * 物理表列契约与 PgVectorStore 对齐（{@code id}/{@code content}/{@code metadata}/{@code embedding}），
 * 以便 {@link cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper} 两库共用。
 */
public class VastbaseVectorStore implements VectorStore {

    private static final Logger log = LoggerFactory.getLogger(VastbaseVectorStore.class);

    /** 指南默认；会话级召回候选数，事务内 SET LOCAL。 */
    public static final int DEFAULT_HNSW_EF_SEARCH = 100;
    /** 指南 graph_index 默认 m。 */
    public static final int DEFAULT_GRAPH_INDEX_M = 16;
    /** 指南 graph_index 默认 ef_construction。 */
    public static final int DEFAULT_GRAPH_INDEX_EF_CONSTRUCTION = 64;

    private static final String COLUMN_ID = "id";
    private static final String COLUMN_CONTENT = "content";
    private static final String COLUMN_METADATA = "metadata";
    private static final String COLUMN_EMBEDDING = "embedding";
    private static final String COLUMN_DISTANCE = "distance";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };
    private static final BatchingStrategy DEFAULT_BATCHING = new TokenCountBatchingStrategy();
    private static final EmbeddingOptions DEFAULT_EMBEDDING_OPTIONS = EmbeddingOptions.builder().build();
    /** 事务内 GUC；取值见 {@link #DEFAULT_HNSW_EF_SEARCH}。 */
    private static final String SET_LOCAL_HNSW_EF_SEARCH_SQL =
            "SET LOCAL hnsw_ef_search = " + DEFAULT_HNSW_EF_SEARCH;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final EmbeddingModel embeddingModel;
    private final String schemaName;
    private final String fullyQualifiedTableName;
    private final String vectorIndexName;
    private final int dimensions;
    private final String insertUpsertSql;
    private final String deleteByIdSql;
    private final RowMapper<Document> documentRowMapper = this::mapDocument;

    public VastbaseVectorStore(JdbcTemplate jdbcTemplate,
                               TransactionTemplate transactionTemplate,
                               EmbeddingModel embeddingModel,
                               String schemaName,
                               String tableName,
                               int dimensions) {
        Assert.notNull(jdbcTemplate, "jdbcTemplate must not be null");
        Assert.notNull(transactionTemplate, "transactionTemplate must not be null");
        Assert.notNull(embeddingModel, "embeddingModel must not be null");
        Assert.hasText(schemaName, "schemaName must not be blank");
        Assert.hasText(tableName, "tableName must not be blank");
        Assert.isTrue(dimensions > 0, "dimensions must be > 0");
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.embeddingModel = embeddingModel;
        this.schemaName = schemaName;
        this.fullyQualifiedTableName = schemaName + "." + tableName;
        this.vectorIndexName = CorpusKey.vectorIndexName(tableName);
        this.dimensions = dimensions;
        this.insertUpsertSql = "INSERT INTO " + this.fullyQualifiedTableName
                + " (" + COLUMN_ID + ", " + COLUMN_CONTENT + ", " + COLUMN_METADATA + ", " + COLUMN_EMBEDDING + ") "
                + "VALUES (?::uuid, ?, ?::json, ?::floatvector) "
                + "ON CONFLICT (" + COLUMN_ID + ") DO UPDATE SET "
                + COLUMN_CONTENT + " = EXCLUDED." + COLUMN_CONTENT + ", "
                + COLUMN_METADATA + " = EXCLUDED." + COLUMN_METADATA + ", "
                + COLUMN_EMBEDDING + " = EXCLUDED." + COLUMN_EMBEDDING;
        this.deleteByIdSql = "DELETE FROM " + this.fullyQualifiedTableName + " WHERE " + COLUMN_ID + " = ?::uuid";
    }

    /** 建表 / 建索引；手动 new 后须显式调用（对齐 PgVectorStore.afterPropertiesSet）。 */
    public void afterPropertiesSet() {
        log.info("Initializing VastbaseVectorStore schema for table {} (dimensions={})",
                fullyQualifiedTableName, dimensions);
        jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS " + schemaName);
        jdbcTemplate.execute(buildCreateTableSql());
        jdbcTemplate.execute(buildCreateIndexSql());
    }

    /** 包可见，供单测断言 DDL。 */
    String buildCreateTableSql() {
        // 显式 ASTORE（决策 10）；id 无 DEFAULT（决策 8，应用侧生成 UUID）
        return "CREATE TABLE IF NOT EXISTS " + fullyQualifiedTableName + " ("
                + COLUMN_ID + " uuid PRIMARY KEY, "
                + COLUMN_CONTENT + " text, "
                + COLUMN_METADATA + " json, "
                + COLUMN_EMBEDDING + " floatvector(" + dimensions + ")"
                + ") WITH (storage_type=astore)";
    }

    /** 包可见，供单测断言 DDL。 */
    String buildCreateIndexSql() {
        return "CREATE INDEX IF NOT EXISTS " + vectorIndexName
                + " ON " + fullyQualifiedTableName
                + " USING graph_index (" + COLUMN_EMBEDDING + " floatvector_cosine_ops)"
                + " WITH (m=" + DEFAULT_GRAPH_INDEX_M
                + ", ef_construction=" + DEFAULT_GRAPH_INDEX_EF_CONSTRUCTION + ")";
    }

    @Override
    public void add(@NonNull List<Document> documents) {
        Assert.notNull(documents, "documents must not be null");
        if (documents.isEmpty()) {
            return;
        }
        List<float[]> embeddings = embeddingModel.embed(documents, DEFAULT_EMBEDDING_OPTIONS, DEFAULT_BATCHING);
        jdbcTemplate.batchUpdate(insertUpsertSql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                Document document = documents.get(i);
                ps.setString(1, resolveDocumentUuid(document));
                String text = document.getText();
                ps.setString(2, text == null ? "" : text);
                ps.setString(3, toJson(document.getMetadata()));
                ps.setString(4, toFloatVectorLiteral(embeddings.get(i)));
            }

            @Override
            public int getBatchSize() {
                return documents.size();
            }
        });
    }

    @Override
    public void delete(@NonNull List<String> idList) {
        Assert.notNull(idList, "idList must not be null");
        if (idList.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate(deleteByIdSql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                ps.setString(1, requireUuidString(idList.get(i)));
            }

            @Override
            public int getBatchSize() {
                return idList.size();
            }
        });
    }

    @Override
    public void delete(@NonNull Filter.Expression filterExpression) {
        Assert.notNull(filterExpression, "filterExpression must not be null");
        VastbaseMetadataFilterConverter.ConvertedFilter converted =
                VastbaseMetadataFilterConverter.convert(filterExpression);
        if (converted.isEmpty()) {
            throw new VastCortexRagException("delete by filter requires a non-empty filter expression");
        }
        String sql = "DELETE FROM " + fullyQualifiedTableName + " WHERE " + converted.sqlFragment();
        jdbcTemplate.update(sql, converted.params().toArray());
    }

    @Override
    @NonNull
    public List<Document> similaritySearch(@NonNull SearchRequest request) {
        Assert.notNull(request, "SearchRequest must not be null");
        Assert.hasText(request.getQuery(), "query must not be blank");

        String embeddingLiteral = toFloatVectorLiteral(embeddingModel.embed(request.getQuery()));
        double distanceThreshold = 1.0d - request.getSimilarityThreshold();
        VastbaseMetadataFilterConverter.ConvertedFilter converted =
                VastbaseMetadataFilterConverter.convert(request.getFilterExpression());

        StringBuilder sql = new StringBuilder();
        sql.append("SELECT ").append(COLUMN_ID).append(", ").append(COLUMN_CONTENT).append(", ")
                .append(COLUMN_METADATA).append(", ")
                .append(COLUMN_EMBEDDING).append(" <=> ?::floatvector AS ").append(COLUMN_DISTANCE)
                .append(" FROM ").append(fullyQualifiedTableName)
                .append(" WHERE ").append(COLUMN_EMBEDDING).append(" <=> ?::floatvector <= ?");
        List<Object> params = new ArrayList<>();
        params.add(embeddingLiteral);
        params.add(embeddingLiteral);
        params.add(distanceThreshold);
        if (!converted.isEmpty()) {
            sql.append(" AND ").append(converted.sqlFragment());
            params.addAll(converted.params());
        }
        sql.append(" ORDER BY ").append(COLUMN_DISTANCE).append(" LIMIT ?");
        params.add(request.getTopK());

        String querySql = sql.toString();
        Object[] queryArgs = params.toArray();
        List<Document> hits = transactionTemplate.execute(status -> {
            jdbcTemplate.execute(SET_LOCAL_HNSW_EF_SEARCH_SQL);
            return jdbcTemplate.query(querySql, documentRowMapper, queryArgs);
        });
        return hits == null ? List.of() : hits;
    }

    @Override
    @NonNull
    public <T> Optional<T> getNativeClient() {
        return Optional.empty();
    }

    private Document mapDocument(ResultSet rs, int rowNum) throws SQLException {
        // 用 rs.getString 绕开 PG JDBC 的 UUID.fromString 严格解析，某些行的 id 列值
        // (紧凑hex/大写变体) 会让 PgResultSet.getUUID 抛 PSQLException: Invalid UUID data
        String id = rs.getString(COLUMN_ID);
        String content = rs.getString(COLUMN_CONTENT);
        Map<String, Object> metadata = parseMetadata(rs.getString(COLUMN_METADATA));
        double score = 1.0d - rs.getDouble(COLUMN_DISTANCE);
        return Document.builder()
                .id(id == null ? "" : id)
                .text(content == null ? "" : content)
                .metadata(metadata)
                .score(score)
                .build();
    }

    /**
     * 向量行 id 必须是标准 UUID 文本（与 Spring AI {@code RandomIdGenerator} / {@code ?::uuid} 一致）。
     */
    static String resolveDocumentUuid(Document document) {
        String raw = document.getId();
        if (raw.isBlank()) {
            return UUID.randomUUID().toString();
        }
        return requireUuidString(raw);
    }

    static String requireUuidString(String raw) {
        try {
            return UUID.fromString(raw.trim()).toString();
        } catch (IllegalArgumentException e) {
            throw new VastCortexRagException("document id must be a UUID: " + raw, e);
        }
    }

    private static String toJson(Map<String, Object> metadata) {
        Map<String, Object> map = metadata == null ? Map.of() : metadata;
        try {
            return OBJECT_MAPPER.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            throw new VastCortexRagException("failed to serialize document metadata", e);
        }
    }

    private static Map<String, Object> parseMetadata(String json) {
        if (!StringUtils.hasText(json)) {
            return new HashMap<>();
        }
        try {
            Map<String, Object> map = OBJECT_MAPPER.readValue(json, MAP_TYPE);
            return map == null ? new HashMap<>() : new HashMap<>(map);
        } catch (JsonProcessingException e) {
            throw new VastCortexRagException("failed to parse document metadata json", e);
        }
    }

    /** 文本形态绑定：{@code '[1.0,2.0]'::floatvector}。 */
    static String toFloatVectorLiteral(float[] embedding) {
        Assert.notNull(embedding, "embedding must not be null");
        StringBuilder sb = new StringBuilder(embedding.length * 8);
        sb.append('[');
        for (int i = 0; i < embedding.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(embedding[i]);
        }
        sb.append(']');
        return sb.toString();
    }
}
