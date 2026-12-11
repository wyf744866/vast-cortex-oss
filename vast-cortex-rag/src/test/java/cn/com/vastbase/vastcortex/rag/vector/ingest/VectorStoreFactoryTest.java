package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.config.RagProperties.VectorBackend;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import cn.com.vastbase.vastcortex.rag.vector.store.VastbaseVectorStore;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link VectorStoreFactory} 工厂分发：backend 选择类型；非法/缺失 fail-fast。
 */
class VectorStoreFactoryTest {

    @Test
    void createVastbaseStoreWhenBackendVastbase() {
        RagProperties props = new RagProperties();
        props.getVector().setBackend(VectorBackend.VASTBASE);
        VectorStoreFactory factory = newFactory(props);
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        VectorStore store = factory.createStore(embeddingModel, "rag_vector_store_rule", 8);
        assertInstanceOf(VastbaseVectorStore.class, store);
    }

    @Test
    void createPgVectorStoreWhenBackendPgvector() {
        RagProperties props = new RagProperties();
        props.getVector().setBackend(VectorBackend.PGVECTOR);
        VectorStoreFactory factory = newFactory(props);
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        VectorStore store = factory.createStore(embeddingModel, "rag_vector_store_rule", 8);
        assertInstanceOf(PgVectorStore.class, store);
    }

    @Test
    void missingBackendFailsFast() {
        RagProperties props = new RagProperties();
        VectorStoreFactory factory = newFactory(props);
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        assertThrows(IllegalStateException.class,
                () -> factory.createStore(embeddingModel, "rag_vector_store_rule", 8));
    }

    @Test
    void blankBackendStringFailsOnBind() {
        RagProperties.Vector vector = new RagProperties.Vector();
        assertThrows(IllegalArgumentException.class, () -> vector.setBackend(""));
        assertThrows(IllegalArgumentException.class, () -> vector.setBackend("mysql"));
    }

    private static VectorStoreFactory newFactory(RagProperties props) {
        DataSource dataSource = mock(DataSource.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        doNothing().when(jdbc).execute(anyString());
        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.dataSource()).thenReturn(dataSource);
        when(jdbcHelper.jdbcTemplate()).thenReturn(jdbc);
        return new VectorStoreFactory(props, jdbcHelper);
    }
}
