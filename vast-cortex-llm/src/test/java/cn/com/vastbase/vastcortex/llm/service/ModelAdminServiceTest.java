package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.llm.handler.ChatModelHandler;
import cn.com.vastbase.vastcortex.llm.handler.EmbeddingModelHandler;
import cn.com.vastbase.vastcortex.llm.handler.ModelTypeHandler;
import cn.com.vastbase.vastcortex.llm.handler.OcrModelHandler;
import cn.com.vastbase.vastcortex.llm.handler.RerankModelHandler;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.registry.CatalogRuntimeRefresher;
import cn.com.vastbase.vastcortex.llm.registry.ModelRegistry;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.llm.service.impl.ModelAdminServiceImpl;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelAdminServiceTest {

    @Mock
    private ModelConfigService repository;
    @Mock
    private ChatModelHandler chatHandler;
    @Mock
    private EmbeddingModelHandler embeddingHandler;
    @Mock
    private LlmProviderService providerService;
    @Mock
    private SystemModelService systemModelService;
    @Mock
    private ConfigRevisionService configRevisionService;
    @Mock
    private ModelConnectionResolver connectionResolver;
    @Mock
    private CatalogRuntimeRefresher runtimeRefresher;
    @Mock
    private RerankModelHandler rerankModelHandler;
    @Mock
    private OcrModelHandler ocrModelHandler;

    private ModelRegistry registry;
    private ModelAdminService service;

    @BeforeEach
    void setUp() {
        registry = new ModelRegistry();
        when(chatHandler.type()).thenReturn(ModelType.CHAT);
        when(embeddingHandler.type()).thenReturn(ModelType.EMBEDDING);
        lenient().when(connectionResolver.attach(any())).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(providerService.require(any())).thenReturn(new LlmProvider());
        service = new ModelAdminServiceImpl(repository, registry,
                List.<ModelTypeHandler>of(chatHandler, embeddingHandler),
                providerService, systemModelService, configRevisionService,
                connectionResolver, runtimeRefresher, rerankModelHandler, ocrModelHandler);
    }

    @Test
    void deleteReleasesSystemSlotAndBumpsRevision() {
        ModelConfig cfg = config("m1");
        when(repository.findById("m1")).thenReturn(Optional.of(cfg));

        service.delete("m1", ModelType.CHAT);

        verify(systemModelService).releaseModel("m1");
        verify(repository).deleteById("m1");
        verify(configRevisionService).increment();
    }

    @Test
    void updateRebuildsSnapshot() {
        ModelConfig existing = config("m1");
        when(repository.findById("m1")).thenReturn(Optional.of(existing));
        ModelConfig updated = config("m1");
        updated.setProviderId("p1");
        updated.setApiKey("sk-model");

        service.update(updated);

        verify(repository).save(argThat(saved -> saved.getBaseUrl() == null && "sk-model".equals(saved.getApiKey())));
        verify(runtimeRefresher).refresh(updated);
        verify(configRevisionService).increment();
    }

    @Test
    void createPersistsModelApiKeyAndDropsBaseUrl() {
        ModelConfig created = config("m2");
        created.setId(null);
        created.setApiKey("sk-model");
        created.setBaseUrl("https://must-not-store.example");
        when(repository.existsById(any())).thenReturn(false);

        service.create(created);

        verify(repository).save(argThat(saved -> saved.getBaseUrl() == null && "sk-model".equals(saved.getApiKey())));
    }

    @Test
    void updateClearsBlankModelApiKey() {
        ModelConfig existing = config("m1");
        when(repository.findById("m1")).thenReturn(Optional.of(existing));
        ModelConfig updated = config("m1");
        updated.setApiKey("  ");

        service.update(updated);

        verify(repository).save(argThat(saved -> saved.getBaseUrl() == null && saved.getApiKey() == null));
    }

    private static ModelConfig config(String id) {
        ModelConfig cfg = new ModelConfig(id, id + "-name", ModelType.CHAT, "https://example.test", "sk", "model",
                0.0, null);
        cfg.setProviderId("p1");
        return cfg;
    }
}
