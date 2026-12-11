package cn.com.vastbase.vastcortex.llm.registry;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.handler.ChatModelHandler;
import cn.com.vastbase.vastcortex.llm.handler.EmbeddingModelHandler;
import cn.com.vastbase.vastcortex.llm.handler.ModelTypeHandler;
import cn.com.vastbase.vastcortex.llm.handler.RerankModelHandler;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ModelBootstrapTest {

    private final List<ModelTypeHandler> handlers = List.of(
            new ChatModelHandler(new LlmProperties()),
            new EmbeddingModelHandler(new LlmProperties()),
            new RerankModelHandler());

    @Test
    void loadsEmbeddingWithEmptyApiKey() {
        ModelConfig emb = new ModelConfig(
                "bge",
                "BAAI/bge-m3",
                ModelType.EMBEDDING,
                "https://example.test/v1",
                "",
                "BAAI/bge-m3",
                null,
                null);

        ModelConfigService repository = mock(ModelConfigService.class);
        when(repository.findAll()).thenReturn(List.of(emb));

        ModelRegistry registry = new ModelRegistry();
        new ModelBootstrap(registry, handlers, repository, passthrough()).run(null);

        assertNotNull(registry.findById("bge"));
    }

    @Test
    void skipsConnectionOnlyTypes() {
        ModelConfig rerank = new ModelConfig(
                "rr",
                "rerank",
                ModelType.RERANK,
                "https://example.test/v1",
                "sk",
                "rerank-model",
                null,
                null);

        ModelConfigService repository = mock(ModelConfigService.class);
        when(repository.findAll()).thenReturn(List.of(rerank));

        ModelRegistry registry = new ModelRegistry();
        new ModelBootstrap(registry, handlers, repository, passthrough()).run(null);

        assertNull(registry.findById("rr"));
    }

    private static ModelConnectionResolver passthrough() {
        ModelConnectionResolver resolver = mock(ModelConnectionResolver.class);
        when(resolver.attach(any())).thenAnswer(invocation -> invocation.getArgument(0));
        return resolver;
    }
}
