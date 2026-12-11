package cn.com.vastbase.vastcortex.rag.remote.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.adapter.ragflow.RagflowKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RemoteRetrievalConfigSupportTest {

    private RemoteRetrievalConfigSupport support;

    @BeforeEach
    void setUp() {
        support = new RemoteRetrievalConfigSupport(
                new RemoteKnowledgeAdapterRegistry(List.of(new RagflowKnowledgeAdapter())));
    }

    @Test
    void nullConfigReturnsNull() {
        assertThat(support.normalizeOrNull(RemoteKnowledgeType.RAGFLOW.getValue(), null)).isNull();
    }

    @Test
    void emptyConfigReturnsNull() {
        assertThat(support.normalizeOrNull(
                RemoteKnowledgeType.RAGFLOW.getValue(), RemoteRetrievalConfig.empty())).isNull();
    }

    @Test
    void keepsExplicitTopK() {
        RemoteRetrievalConfig raw = new RemoteRetrievalConfig();
        raw.setTopK(3);
        RemoteRetrievalConfig out = support.normalizeOrNull(RemoteKnowledgeType.RAGFLOW.getValue(), raw);
        assertThat(out).isNotNull();
        assertThat(out.getTopK()).isEqualTo(3);
        assertThat(out.getSimilarityThreshold()).isNull();
    }

    @Test
    void rejectsOutOfRangeSimilarity() {
        RemoteRetrievalConfig raw = new RemoteRetrievalConfig();
        raw.setSimilarityThreshold(1.5);
        assertThatThrownBy(() -> support.normalizeOrNull(RemoteKnowledgeType.RAGFLOW.getValue(), raw))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("similarityThreshold");
    }

    @Test
    void rejectsUnknownExtraKey() {
        RemoteRetrievalConfig raw = new RemoteRetrievalConfig();
        raw.setExtra(Map.of("rerankModel", "x"));
        assertThatThrownBy(() -> support.normalizeOrNull(RemoteKnowledgeType.RAGFLOW.getValue(), raw))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("rerankModel");
    }
}
