package cn.com.vastbase.vastcortex.rag.remote.adapter;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.remote.adapter.ragflow.RagflowKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnsupportedTypeException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RemoteKnowledgeAdapterRegistryTest {

    @Test
    void requireSupportedRejectsUnknownType() {
        RemoteKnowledgeAdapterRegistry registry = new RemoteKnowledgeAdapterRegistry(
                List.of(new RagflowKnowledgeAdapter()));
        assertThatThrownBy(() -> registry.requireSupported("dify"))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("dify");
    }

    @Test
    void getThrowsDedicatedExceptionForUnknownType() {
        RemoteKnowledgeAdapterRegistry registry = new RemoteKnowledgeAdapterRegistry(
                List.of(new RagflowKnowledgeAdapter()));
        assertThatThrownBy(() -> registry.get("dify"))
                .isInstanceOf(RemoteKnowledgeUnsupportedTypeException.class)
                .hasMessageContaining("dify");
    }

    @Test
    void requireSupportedAcceptsRagflow() {
        RemoteKnowledgeAdapterRegistry registry = new RemoteKnowledgeAdapterRegistry(
                List.of(new RagflowKnowledgeAdapter()));
        assertThat(registry.requireSupported("ragflow").type()).isEqualTo("ragflow");
    }
}
