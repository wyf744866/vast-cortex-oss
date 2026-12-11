package cn.com.vastbase.vastcortex.llm.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.mapper.LlmProviderMapper;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.registry.CatalogRuntimeRefresher;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LlmProviderServiceImplTest {

    @Mock
    private LlmProviderMapper mapper;
    @Mock
    private LlmCryptoService crypto;
    @Mock
    private ModelConfigService modelConfigService;
    @Mock
    private ConfigRevisionService configRevisionService;
    @Mock
    private CatalogRuntimeRefresher runtimeRefresher;
    @Mock
    private LlmProperties llmProperties;

    private LlmProviderServiceImpl service;

    @BeforeEach
    void setUp() {
        // mock mapper 不会触发 MP 注册实体元数据；Service 内 LambdaUpdateWrapper.set() 立即解析列名，
        // 需显式初始化 TableInfo（幂等）
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), LlmProvider.class);
        when(llmProperties.getReadTimeout()).thenReturn(Duration.ofSeconds(1));
        when(llmProperties.getConnectTimeout()).thenReturn(Duration.ofSeconds(1));
        service = new LlmProviderServiceImpl(
                mapper,
                crypto,
                modelConfigService,
                configRevisionService,
                runtimeRefresher,
                llmProperties);
    }

    @Test
    void updateRefreshesRuntimeSoGatewayUsesNewBaseUrl() {
        LlmProvider incoming = new LlmProvider();
        incoming.setId("p1");
        incoming.setName("renamed");
        incoming.setBaseUrl("https://new.example/v1");
        LlmProvider existing = new LlmProvider();
        existing.setId("p1");
        existing.setApiKey("cipher-text");
        when(mapper.selectById("p1")).thenReturn(existing);
        when(modelConfigService.findByProviderId("p1")).thenReturn(List.of());

        service.update(incoming);

        verify(runtimeRefresher).refreshProvider("p1");
        verify(configRevisionService).increment();
    }

    @Test
    void updateRejectsBaseUrlThatBreaksLinkedAbsoluteModels() {
        LlmProvider incoming = new LlmProvider();
        incoming.setId("p1");
        incoming.setName("renamed");
        // 相对路径：absolute 拆不出 scheme/authority
        incoming.setBaseUrl("v1/conmon-embeddings");
        ModelConfig absoluteEmb = new ModelConfig(
                "e1", "emb", ModelType.EMBEDDING,
                "http://172.16.107.21:8001/v1/conmon-embeddings", "sk", "bge", null, null);
        absoluteEmb.setPathStyle(PathStyle.ABSOLUTE);
        absoluteEmb.setProviderId("p1");
        when(modelConfigService.findByProviderId("p1")).thenReturn(List.of(absoluteEmb));

        assertThrows(VastCortexBadRequestException.class, () -> service.update(incoming));
        verify(runtimeRefresher, never()).refreshProvider("p1");
        verify(configRevisionService, never()).increment();
    }

    @Test
    void findByIdDecryptsCopyAndLeavesCachedCiphertext() {
        LlmProvider cached = new LlmProvider();
        cached.setId("p1");
        cached.setName("海量数据");
        cached.setBaseUrl("http://172.16.105.104:3000/v1");
        cached.setApiKey("cipher-text");
        when(mapper.selectById("p1")).thenReturn(cached);
        when(crypto.decrypt("cipher-text")).thenReturn("sk-live-key");

        LlmProvider found = service.findById("p1").orElseThrow();

        assertEquals("sk-live-key", found.getApiKey());
        assertEquals("cipher-text", cached.getApiKey());
        assertNotSame(cached, found);
    }

    @Test
    void updateResponseKeepsExistingTemplateId() {
        LlmProvider incoming = new LlmProvider();
        incoming.setId("deepseek");
        incoming.setName("DeepSeek");
        incoming.setBaseUrl("https://api.deepseek.com");
        LlmProvider existing = new LlmProvider();
        existing.setId("deepseek");
        existing.setApiKey("cipher-text");
        existing.setTemplateId("deepseek");
        when(mapper.selectById("deepseek")).thenReturn(existing);
        when(modelConfigService.findByProviderId("deepseek")).thenReturn(List.of());
        when(crypto.decrypt("cipher-text")).thenReturn("sk");

        LlmProvider saved = service.update(incoming);

        assertEquals("deepseek", saved.getTemplateId());
    }
}
