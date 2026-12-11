package cn.com.vastbase.vastcortex.agent.definition.service;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentKnowledges;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteDatasetRef;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteKnowledgeBinding;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.adapter.ragflow.RagflowKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDataset;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetPage;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetQuery;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteRetrievalConfigSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentKnowledgeValidatorTest {

    @Mock
    private CorpusRegistry corpusRegistry;

    @Mock
    private RemoteKnowledgeService remoteKnowledgeService;

    private AgentKnowledgeValidator validator;

    @BeforeEach
    void setUp() {
        RemoteKnowledgeAdapterRegistry adapterRegistry =
                new RemoteKnowledgeAdapterRegistry(List.of(new RagflowKnowledgeAdapter()));
        RemoteRetrievalConfigSupport retrievalSupport =
                new RemoteRetrievalConfigSupport(adapterRegistry);
        validator = new AgentKnowledgeValidator(
                corpusRegistry, remoteKnowledgeService, adapterRegistry, retrievalSupport);
    }

    @Test
    void acceptsEnabledLocalCorpus() {
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL))
                .thenReturn(Optional.of(enabledManual()));
        assertDoesNotThrow(() -> validator.validate(
                AgentKnowledges.of(List.of("manual"), List.of())));
    }

    @Test
    void rejectsDisabledLocalCorpus() {
        CorpusDefinition disabled = new CorpusDefinition(
                BundledCorpusKeys.MANUAL,
                "manual",
                "manual",
                CorpusOrigin.BUNDLED,
                "manual",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
                0,
                0,
                false,
                false);
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(disabled));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> validator.validate(AgentKnowledges.of(List.of("manual"), List.of())));
    }

    @Test
    void rejectsUnknownRemoteDataset() {
        RemoteKnowledgeConnection connection = ragflowConnection("rk-1", true);
        when(remoteKnowledgeService.get("rk-1")).thenReturn(connection);
        RemoteDatasetPage page = new RemoteDatasetPage();
        RemoteDataset live = new RemoteDataset();
        live.setId("d-live");
        page.setItems(List.of(live));
        page.setTotal(1);
        when(remoteKnowledgeService.listDatasets(eq("rk-1"), any(RemoteDatasetQuery.class)))
                .thenReturn(page);

        AgentKnowledges knowledges = AgentKnowledges.of(
                List.of(),
                List.of(RemoteKnowledgeBinding.of(
                        "rk-1", List.of(RemoteDatasetRef.of("d-missing", "Missing")))));

        assertThrows(VastCortexBadRequestException.class, () -> validator.validate(knowledges));
    }

    @Test
    void rejectsUnreachableRemoteOnListDatasets() {
        RemoteKnowledgeConnection connection = ragflowConnection("rk-2", true);
        when(remoteKnowledgeService.get("rk-2")).thenReturn(connection);
        when(remoteKnowledgeService.listDatasets(eq("rk-2"), any(RemoteDatasetQuery.class)))
                .thenThrow(RemoteKnowledgeUnavailableException.upstream("timeout"));

        AgentKnowledges knowledges = AgentKnowledges.of(
                List.of(),
                List.of(RemoteKnowledgeBinding.of(
                        "rk-2", List.of(RemoteDatasetRef.of("d1", "Demo")))));

        assertThrows(VastCortexBadRequestException.class, () -> validator.validate(knowledges));
    }

    @Test
    void rejectsMissingRemoteConnection() {
        when(remoteKnowledgeService.get("ghost")).thenThrow(new VastCortexNotFoundException("missing"));
        AgentKnowledges knowledges = AgentKnowledges.of(
                List.of(),
                List.of(RemoteKnowledgeBinding.of(
                        "ghost", List.of(RemoteDatasetRef.of("d1", "Demo")))));
        assertThrows(VastCortexBadRequestException.class, () -> validator.validate(knowledges));
    }

    private static CorpusDefinition enabledManual() {
        return new CorpusDefinition(
                BundledCorpusKeys.MANUAL,
                "manual",
                "manual",
                CorpusOrigin.BUNDLED,
                "manual",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
                0,
                0,
                true,
                false);
    }

    private static RemoteKnowledgeConnection ragflowConnection(String id, boolean enabled) {
        RemoteKnowledgeConnection connection = new RemoteKnowledgeConnection();
        connection.setId(id);
        connection.setName("RAGFlow");
        connection.setType(RemoteKnowledgeType.RAGFLOW.getValue());
        connection.setEnabled(enabled);
        return connection;
    }
}