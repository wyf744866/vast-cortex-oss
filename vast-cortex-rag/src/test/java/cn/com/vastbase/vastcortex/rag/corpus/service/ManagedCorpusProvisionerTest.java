package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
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
}
