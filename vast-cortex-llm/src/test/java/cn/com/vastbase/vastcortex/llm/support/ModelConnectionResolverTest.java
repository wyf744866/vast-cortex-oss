package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.mapper.LlmProviderMapper;
import cn.com.vastbase.vastcortex.llm.model.ChatDialect;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ModelConnectionResolverTest {

    @Test
    void attachCopiesProviderConnectionWithoutMutatingCatalog() {
        LlmProviderMapper mapper = mock(LlmProviderMapper.class);
        LlmCryptoService crypto = mock(LlmCryptoService.class);
        when(mapper.selectById("p1")).thenReturn(providerRow("https://upstream.example/v1", "enc-live"));
        when(crypto.decrypt("enc-live")).thenReturn("sk-live");

        ModelConfig catalog = catalog(null, null);

        ModelConfig attached = new ModelConnectionResolver(mapper, crypto).attach(catalog);

        assertEquals("https://upstream.example/v1", attached.getBaseUrl());
        assertEquals("sk-live", attached.getApiKey());
        assertEquals(ChatDialect.OPENAI, attached.getChatDialect());
        assertNull(catalog.getBaseUrl());
        assertNull(catalog.getApiKey());
        assertNull(catalog.getChatDialect());
    }

    @Test
    void attachCarriesBuiltinDialectWithoutWritingCatalog() {
        LlmProviderMapper mapper = mock(LlmProviderMapper.class);
        LlmCryptoService crypto = mock(LlmCryptoService.class);
        LlmProvider row = providerRow("https://api.deepseek.com", "enc-live");
        row.setTemplateId(ChatDialect.DEEPSEEK);
        when(mapper.selectById("p1")).thenReturn(row);
        when(crypto.decrypt("enc-live")).thenReturn("sk-live");

        ModelConfig catalog = catalog(null, null);
        ModelConfig attached = new ModelConnectionResolver(mapper, crypto).attach(catalog);

        assertEquals(ChatDialect.DEEPSEEK, attached.getChatDialect());
        assertNull(catalog.getChatDialect());
    }

    @Test
    void attachPrefersNonBlankModelApiKeyAndAlwaysUsesProviderBaseUrl() {
        LlmProviderMapper mapper = mock(LlmProviderMapper.class);
        LlmCryptoService crypto = mock(LlmCryptoService.class);
        when(mapper.selectById("p1")).thenReturn(providerRow("https://provider.example/v1", "enc-provider"));
        when(crypto.decrypt("enc-provider")).thenReturn("sk-provider");

        ModelConfig catalog = catalog("https://stale.example", "sk-model");

        ModelConfig attached = new ModelConnectionResolver(mapper, crypto).attach(catalog);

        assertEquals("https://provider.example/v1", attached.getBaseUrl());
        assertEquals("sk-model", attached.getApiKey());
        assertEquals("https://stale.example", catalog.getBaseUrl());
        assertEquals("sk-model", catalog.getApiKey());
    }

    @Test
    void attachFallsBackToProviderApiKeyWhenModelKeyBlank() {
        LlmProviderMapper mapper = mock(LlmProviderMapper.class);
        LlmCryptoService crypto = mock(LlmCryptoService.class);
        when(mapper.selectById("p1")).thenReturn(providerRow("https://provider.example/v1", "enc-provider"));
        when(crypto.decrypt("enc-provider")).thenReturn("sk-provider");

        ModelConfig catalog = catalog(null, "  ");

        ModelConfig attached = new ModelConnectionResolver(mapper, crypto).attach(catalog);

        assertEquals("https://provider.example/v1", attached.getBaseUrl());
        assertEquals("sk-provider", attached.getApiKey());
    }

    @Test
    void attachCopiesProviderHeadersWithoutWritingCatalog() {
        LlmProviderMapper mapper = mock(LlmProviderMapper.class);
        LlmCryptoService crypto = mock(LlmCryptoService.class);
        LlmProvider row = providerRow("https://provider.example/v1", "enc-provider");
        row.setHeaders(java.util.Map.of("User-ID", "xxx"));
        when(mapper.selectById("p1")).thenReturn(row);
        when(crypto.decrypt("enc-provider")).thenReturn("sk-provider");

        ModelConfig catalog = catalog(null, null);
        ModelConfig attached = new ModelConnectionResolver(mapper, crypto).attach(catalog);

        assertEquals("xxx", attached.getHeaders().get("User-ID"));
        assertNull(catalog.getHeaders());
    }

    private static LlmProvider providerRow(String baseUrl, String cipherApiKey) {
        LlmProvider provider = new LlmProvider();
        provider.setId("p1");
        provider.setBaseUrl(baseUrl);
        provider.setApiKey(cipherApiKey);
        return provider;
    }

    private static ModelConfig catalog(String baseUrl, String apiKey) {
        ModelConfig catalog = new ModelConfig();
        catalog.setId("m1");
        catalog.setProviderId("p1");
        catalog.setModelType(ModelType.EMBEDDING);
        catalog.setModel("text-embed");
        catalog.setBaseUrl(baseUrl);
        catalog.setApiKey(apiKey);
        return catalog;
    }
}
