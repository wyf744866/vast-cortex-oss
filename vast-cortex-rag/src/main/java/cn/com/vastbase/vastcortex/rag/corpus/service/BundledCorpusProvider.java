package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 开源版不附带 BUNDLED 场景库（{@code rule} / {@code manual}）。
 * 启动时清掉历史残留行并加载 {@link CorpusRegistry}。
 */
@Component
@Order(50)
public class BundledCorpusProvider implements ApplicationRunner {

    /** 已下线的 BUNDLED 语料；启动时删除定义行。 */
    private static final CorpusKey RETIRED_PRODUCT_HOWTO = CorpusKey.of("product_howto");

    private final CorpusDefinitionService repository;
    private final CorpusRegistry registry;
    private final CorpusDocumentCountService documentCountService;

    public BundledCorpusProvider(
            CorpusDefinitionService repository,
            CorpusRegistry registry,
            CorpusDocumentCountService documentCountService) {
        this.repository = repository;
        this.registry = registry;
        this.documentCountService = documentCountService;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureBundledCorporaLoaded();
    }

    /**
     * 清掉开源版不提供的 BUNDLED 行并 reload 注册表。
     * 除启动 {@link ApplicationRunner#run} 外，启动期注册知识检索工具前也会调用。
     */
    public void ensureBundledCorporaLoaded() {
        removeRetiredBundledCorpora();
        registry.reload();
        documentCountService.reconcileAll();
    }

    private void removeRetiredBundledCorpora() {
        repository.delete(RETIRED_PRODUCT_HOWTO);
        repository.delete(BundledCorpusKeys.RULE);
        repository.delete(BundledCorpusKeys.MANUAL);
    }
}
