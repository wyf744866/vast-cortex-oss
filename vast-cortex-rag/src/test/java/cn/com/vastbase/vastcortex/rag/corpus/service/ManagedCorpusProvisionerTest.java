package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ManagedCorpusProvisionerTest {

    @Test
    void provisionFailsWhenEmbeddingUnavailable() {
        EmbeddingGateway gateway = mock(EmbeddingGateway.class);
        when(gateway.currentRuntime()).thenReturn(Optional.empty());
        ManagedCorpusProvisioner provisioner = new ManagedCorpusProvisioner(
                gateway,
                mock(VectorStoreJdbcHelper.class),
                mock(VectorStoreFactory.class));

        assertThrows(VastCortexLLMUnavailableException.class,
                () -> provisioner.provisionVectorTable(CorpusKey.of("demo_kb")));
    }

    @Test
    void provisionClearsExistingTableWhenDimensionsMatch() {
        EmbeddingGateway gateway = mock(EmbeddingGateway.class);
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        when(gateway.currentRuntime()).thenReturn(Optional.of(
                new EmbeddingRuntime("emb-1", "emb", embeddingModel, null, 8)));

        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbcHelper.jdbcTemplate()).thenReturn(jdbc);
        when(jdbcHelper.tableExists(anyString(), anyString())).thenReturn(true);
        when(jdbcHelper.readEmbeddingColumnDimensions(anyString(), anyString())).thenReturn(8);
        when(jdbc.update(anyString())).thenReturn(3);

        VectorStoreFactory factory = mock(VectorStoreFactory.class);
        when(factory.resolveEmbeddingDimensions(any(EmbeddingRuntime.class))).thenReturn(8);

        ManagedCorpusProvisioner provisioner = new ManagedCorpusProvisioner(gateway, jdbcHelper, factory);
        CorpusKey key = CorpusKey.of("demo_kb");
        provisioner.provisionVectorTable(key);

        verify(jdbc).update(eq("DELETE FROM " + VectorStoreFactory.VECTOR_SCHEMA + "." + key.vectorTableName()));
        verify(factory, never()).createStore(any(), anyString(), anyInt());
    }

    @Test
    void provisionDropsAndRecreatesWhenDimensionsMismatch() {
        EmbeddingGateway gateway = mock(EmbeddingGateway.class);
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        when(gateway.currentRuntime()).thenReturn(Optional.of(
                new EmbeddingRuntime("emb-1", "emb", embeddingModel, null, 16)));

        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbcHelper.jdbcTemplate()).thenReturn(jdbc);
        when(jdbcHelper.tableExists(anyString(), anyString())).thenReturn(true);
        when(jdbcHelper.readEmbeddingColumnDimensions(anyString(), anyString())).thenReturn(8);
        when(jdbcHelper.indexExists(anyString(), anyString())).thenReturn(false);

        VectorStoreFactory factory = mock(VectorStoreFactory.class);
        when(factory.resolveEmbeddingDimensions(any(EmbeddingRuntime.class))).thenReturn(16);

        ManagedCorpusProvisioner provisioner = new ManagedCorpusProvisioner(gateway, jdbcHelper, factory);
        CorpusKey key = CorpusKey.of("demo_kb");
        provisioner.provisionVectorTable(key);

        verify(jdbcHelper).dropTableIfExists(
                VectorStoreFactory.VECTOR_SCHEMA + "." + key.vectorTableName());
        verify(factory).createStore(eq(embeddingModel), eq(key.vectorTableName()), eq(16));
    }
}
