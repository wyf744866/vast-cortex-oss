package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.mapper.LlmProviderMapper;
import cn.com.vastbase.vastcortex.llm.model.ChatDialect;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.ModelAdminService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BuiltinProviderCatalogSyncTest {

    @Mock
    private LlmProviderMapper providerMapper;
    @Mock
    private ModelConfigService modelConfigService;
    @Mock
    private ModelAdminService modelAdminService;
    @Mock
    private ConfigRevisionService configRevisionService;

    private BuiltinProviderCatalogSync sync;
    private AtomicInteger rollbacks;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), LlmProvider.class);
        rollbacks = new AtomicInteger();
        sync = new BuiltinProviderCatalogSync(
                providerMapper,
                modelConfigService,
                modelAdminService,
                configRevisionService,
                recordingTransactionManager(rollbacks));
    }

    /**
     * 模拟事务管理器：每次 getTransaction 独立 status；
     * rollback / rollbackOnly-commit 各记一次（对应 PG aborted 后必须结束短事务）。
     */
    private static PlatformTransactionManager recordingTransactionManager(AtomicInteger rollbacks) {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                if (status.isRollbackOnly()) {
                    rollbacks.incrementAndGet();
                }
            }

            @Override
            public void rollback(TransactionStatus status) {
                rollbacks.incrementAndGet();
            }
        };
    }

    @Test
    void syncCreatesMissingBuiltinRows() {
        when(providerMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        when(providerMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        sync.sync();

        ArgumentCaptor<LlmProvider> captor = ArgumentCaptor.forClass(LlmProvider.class);
        verify(providerMapper, times(BuiltinProviderTemplates.all().size())).insert(captor.capture());
        LlmProvider deepseek = captor.getAllValues().stream()
                .filter(row -> ChatDialect.DEEPSEEK.equals(row.getTemplateId()))
                .findFirst()
                .orElseThrow();
        assertEquals(ChatDialect.DEEPSEEK, deepseek.getId());
        assertEquals(ChatDialect.DEEPSEEK, deepseek.getTemplateId());
        assertEquals("https://api.deepseek.com", deepseek.getBaseUrl());
        LlmProvider minimax = captor.getAllValues().stream()
                .filter(row -> ChatDialect.MINIMAX.equals(row.getTemplateId()))
                .findFirst()
                .orElseThrow();
        assertEquals("https://api.minimaxi.com/v1", minimax.getBaseUrl());
        verify(configRevisionService).increment();
        assertEquals(0, rollbacks.get());
    }

    @Test
    void syncSkipsExistingTemplateAndDoesNotBumpWhenIdle() {
        LlmProvider anyExisting = new LlmProvider();
        anyExisting.setId(ChatDialect.DEEPSEEK);
        anyExisting.setTemplateId(ChatDialect.DEEPSEEK);
        when(providerMapper.selectOne(any(Wrapper.class))).thenReturn(anyExisting);
        when(providerMapper.selectList(any(Wrapper.class))).thenReturn(List.of(anyExisting));

        sync.sync();

        verify(providerMapper, never()).insert(any(LlmProvider.class));
        verify(providerMapper, never()).deleteById(any(String.class));
        verify(configRevisionService, never()).increment();
    }

    @Test
    void syncTreatsDuplicateKeyAsRollbackOfSeedTxnOnly() {
        when(providerMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        when(providerMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        doThrow(new DuplicateKeyException("uk")).when(providerMapper).insert(any(LlmProvider.class));

        sync.sync();

        // 每个模板一次独立短事务 insert；冲突后 setRollbackOnly，不污染后续 selectList
        verify(providerMapper, times(BuiltinProviderTemplates.all().size())).insert(any(LlmProvider.class));
        verify(providerMapper).selectList(any(Wrapper.class));
        verify(configRevisionService, never()).increment();
        assertEquals(BuiltinProviderTemplates.all().size(), rollbacks.get());
    }

    @Test
    void syncDoesNotDeleteUnknownTemplateOutsideRetiredList() {
        LlmProvider stale = new LlmProvider();
        stale.setId("legacy-vendor");
        stale.setTemplateId("legacy-vendor");
        LlmProvider anyExisting = new LlmProvider();
        anyExisting.setId(ChatDialect.DEEPSEEK);
        anyExisting.setTemplateId(ChatDialect.DEEPSEEK);
        when(providerMapper.selectOne(any(Wrapper.class))).thenReturn(anyExisting);
        when(providerMapper.selectList(any(Wrapper.class))).thenReturn(List.of(stale, anyExisting));

        sync.sync(Set.of());

        verify(providerMapper, never()).deleteById("legacy-vendor");
        verify(modelAdminService, never()).purge(any(), any());
        verify(configRevisionService, never()).increment();
    }

    @Test
    void syncRemovesRetiredBuiltinAndPurgesModels() {
        LlmProvider stale = new LlmProvider();
        stale.setId("legacy-vendor");
        stale.setTemplateId("legacy-vendor");
        LlmProvider keep = new LlmProvider();
        keep.setId(ChatDialect.DEEPSEEK);
        keep.setTemplateId(ChatDialect.DEEPSEEK);

        LlmProvider anyExisting = new LlmProvider();
        anyExisting.setId(ChatDialect.DEEPSEEK);
        anyExisting.setTemplateId(ChatDialect.DEEPSEEK);
        when(providerMapper.selectOne(any(Wrapper.class))).thenReturn(anyExisting);
        when(providerMapper.selectList(any(Wrapper.class))).thenReturn(List.of(stale, keep));

        ModelConfig orphan = new ModelConfig(
                "m-legacy", "legacy", ModelType.CHAT,
                "https://old.example", "sk", "m", null, null);
        orphan.setProviderId("legacy-vendor");
        when(modelConfigService.findByProviderId("legacy-vendor")).thenReturn(List.of(orphan));

        sync.sync(Set.of("legacy-vendor"));

        verify(modelAdminService).purge("m-legacy", ModelType.CHAT);
        verify(providerMapper).deleteById("legacy-vendor");
        verify(configRevisionService).increment();
    }

    @Test
    void findNormalizesCaseAndCustomHasOpenaiDialect() {
        assertTrue(BuiltinProviderTemplates.find("DeepSeek").isPresent());
        assertEquals(ChatDialect.DEEPSEEK, BuiltinProviderTemplates.resolveDialect("DeepSeek"));
        assertNull(new LlmProvider().getTemplateId());
        assertEquals(ChatDialect.OPENAI, BuiltinProviderTemplates.resolveDialect(null));
    }
}
