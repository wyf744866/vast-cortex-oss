package cn.com.vastbase.vastcortex.rag.remote.service;

import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.adapter.ragflow.RagflowKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.entity.RemoteKnowledgeConnectionRecord;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
import cn.com.vastbase.vastcortex.rag.remote.mapper.RemoteKnowledgeConnectionMapper;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RemoteKnowledgeConnectionAccessTest {

    private static final String CRYPTO_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    @Mock
    private RemoteKnowledgeConnectionMapper mapper;

    private LlmCryptoService crypto;
    private RemoteKnowledgeConnectionAccess access;

    @BeforeEach
    void setUp() {
        crypto = LlmCryptoService.withKey(CRYPTO_KEY);
        RemoteKnowledgeAdapterRegistry registry = new RemoteKnowledgeAdapterRegistry(
                List.of(new RagflowKnowledgeAdapter()));
        access = new RemoteKnowledgeConnectionAccess(mapper, crypto, registry);
    }

    @Test
    void requireEnabledRejectsMissing() {
        when(mapper.selectById("missing")).thenReturn(null);
        assertThatThrownBy(() -> access.requireEnabled("missing"))
                .isInstanceOf(RemoteKnowledgeUnavailableException.class)
                .extracting(ex -> ((RemoteKnowledgeUnavailableException) ex).getReason())
                .isEqualTo(RemoteKnowledgeUnavailableException.Reason.NOT_FOUND);
    }

    @Test
    void requireEnabledRejectsDisabled() {
        RemoteKnowledgeConnectionRecord row = enabledRow("kb-1", false);
        when(mapper.selectById("kb-1")).thenReturn(row);
        assertThatThrownBy(() -> access.requireEnabled("kb-1"))
                .isInstanceOf(RemoteKnowledgeUnavailableException.class)
                .extracting(ex -> ((RemoteKnowledgeUnavailableException) ex).getReason())
                .isEqualTo(RemoteKnowledgeUnavailableException.Reason.DISABLED);
    }

    @Test
    void requireAdapterRejectsUnknownType() {
        RemoteKnowledgeConnection connection = new RemoteKnowledgeConnection();
        connection.setType("dify");
        assertThatThrownBy(() -> access.requireAdapter(connection))
                .isInstanceOf(RemoteKnowledgeUnavailableException.class)
                .extracting(ex -> ((RemoteKnowledgeUnavailableException) ex).getReason())
                .isEqualTo(RemoteKnowledgeUnavailableException.Reason.UNSUPPORTED_TYPE);
    }

    @Test
    void requireEnabledAndAdapterForRagflow() {
        when(mapper.selectById("kb-1")).thenReturn(enabledRow("kb-1", true));
        RemoteKnowledgeConnection connection = access.requireEnabled("kb-1");
        assertThat(connection.getId()).isEqualTo("kb-1");
        assertThat(access.requireAdapter(connection).type()).isEqualTo("ragflow");
    }

    private RemoteKnowledgeConnectionRecord enabledRow(String id, boolean enabled) {
        RemoteKnowledgeConnection domain = new RemoteKnowledgeConnection();
        domain.setId(id);
        domain.setName(id);
        domain.setType(RemoteKnowledgeType.RAGFLOW.getValue());
        domain.setBaseUrl("https://rag.example");
        domain.setApiKey("sk");
        domain.setEnabled(enabled);
        RemoteKnowledgeConnectionRecord row = RemoteKnowledgeConnectionRecord.of(domain, crypto);
        row.setId(id);
        return row;
    }
}
