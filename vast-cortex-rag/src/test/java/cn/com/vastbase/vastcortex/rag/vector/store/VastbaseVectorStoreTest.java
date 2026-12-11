package cn.com.vastbase.vastcortex.rag.vector.store;

import cn.com.vastbase.vastcortex.common.exception.VastCortexRagException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VastbaseVectorStoreTest {

    private static final String VECTOR_SCHEMA = "vast_cortex";
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private EmbeddingModel embeddingModel;
    private VastbaseVectorStore store;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        tx = mock(TransactionTemplate.class);
        embeddingModel = mock(EmbeddingModel.class);
        store = new VastbaseVectorStore(jdbc, tx, embeddingModel, VECTOR_SCHEMA, "rag_vector_store_rule", 8);
    }

    @Test
    void createTableSqlDeclaresAstoreAndNoUuidDefault() {
        String ddl = store.buildCreateTableSql();
        assertTrue(ddl.contains("floatvector(8)"));
        assertTrue(ddl.contains("storage_type=astore"));
        assertTrue(ddl.contains("id uuid PRIMARY KEY"));
        assertFalse(ddl.contains("uuid_generate_v4"));
        assertTrue(ddl.contains("metadata json"));
        assertTrue(ddl.contains("embedding floatvector"));
    }

    @Test
    void createIndexSqlUsesGraphIndexAndDerivedName() {
        String ddl = store.buildCreateIndexSql();
        assertTrue(ddl.contains("rag_vector_store_rule_index"));
        assertTrue(ddl.contains("USING graph_index"));
        assertTrue(ddl.contains("floatvector_cosine_ops"));
        assertTrue(ddl.contains("m=" + VastbaseVectorStore.DEFAULT_GRAPH_INDEX_M));
        assertTrue(ddl.contains("ef_construction=" + VastbaseVectorStore.DEFAULT_GRAPH_INDEX_EF_CONSTRUCTION));
    }

    @Test
    void afterPropertiesSetExecutesCreateTableAndIndex() {
        store.afterPropertiesSet();
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, atLeast(2)).execute(sql.capture());
        List<String> all = sql.getAllValues();
        assertTrue(all.stream().anyMatch(s -> s.contains("CREATE TABLE")));
        assertTrue(all.stream().anyMatch(s -> s.contains("CREATE INDEX")));
        assertTrue(all.stream().anyMatch(s -> s.contains("storage_type=astore")));
    }

    @Test
    void addBindsFloatvectorTextAndApplicationUuid() {
        when(embeddingModel.embed(any(List.class), any(), any())).thenReturn(List.of(new float[]{0.1f, 0.2f}));
        String id = UUID.randomUUID().toString();
        Document doc = Document.builder().id(id).text("hello").metadata(Map.of("k", "v")).build();
        store.add(List.of(doc));
        verify(jdbc).batchUpdate(anyString(), any(BatchPreparedStatementSetter.class));
    }

    @Test
    void resolveDocumentUuidGeneratesHyphenatedUuidWhenBlank() {
        Document doc = mock(Document.class);
        when(doc.getId()).thenReturn("");
        String generated = VastbaseVectorStore.resolveDocumentUuid(doc);
        assertTrue(generated.matches(
                "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
        assertEquals(generated, UUID.fromString(generated).toString());
    }

    @Test
    void resolveDocumentUuidNormalizesValidUuid() {
        Document doc = Document.builder()
                .id("AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE")
                .text("x")
                .build();
        assertEquals("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
                VastbaseVectorStore.resolveDocumentUuid(doc));
    }

    @Test
    void resolveDocumentUuidRejectsNonUuid() {
        Document doc = Document.builder().id("doc-001").text("x").build();
        assertThrows(VastCortexRagException.class, () -> VastbaseVectorStore.resolveDocumentUuid(doc));
    }

    @Test
    void similaritySearchSetsLocalGucInSameTransactionAndUsesArrowFilter() {
        when(embeddingModel.embed("q")).thenReturn(new float[]{0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f});
        when(tx.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());

        SearchRequest request = SearchRequest.builder()
                .query("q")
                .topK(5)
                .similarityThreshold(0.5)
                .filterExpression(new FilterExpressionBuilder().eq("source_db", "oracle").build())
                .build();
        store.similaritySearch(request);

        verify(jdbc).execute("SET LOCAL hnsw_ef_search = " + VastbaseVectorStore.DEFAULT_HNSW_EF_SEARCH);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sqlCaptor.capture(), any(RowMapper.class), any(Object[].class));
        String sql = sqlCaptor.getValue();
        assertTrue(sql.contains("<=> ?::floatvector"));
        assertTrue(sql.contains("metadata->>'source_db' = ?"));
        assertTrue(sql.contains("<= ?"));
        assertFalse(sql.contains("@@"));
        assertFalse(sql.contains("jsonpath"));
        // distance threshold = 1 - 0.5 = 0.5
        assertTrue(sql.contains("ORDER BY distance LIMIT ?"));
    }

    @Test
    void toFloatVectorLiteralFormatsBracketList() {
        assertEquals("[1.0,2.5,3.0]", VastbaseVectorStore.toFloatVectorLiteral(new float[]{1.0f, 2.5f, 3.0f}));
    }

    @Test
    void columnContractMatchesSharedJdbcHelperAssumptions() {
        String ddl = store.buildCreateTableSql();
        assertTrue(ddl.contains("id uuid PRIMARY KEY"));
        assertTrue(ddl.contains("content text"));
        assertTrue(ddl.contains("metadata json"));
        assertTrue(ddl.contains("embedding floatvector("));
    }
}
