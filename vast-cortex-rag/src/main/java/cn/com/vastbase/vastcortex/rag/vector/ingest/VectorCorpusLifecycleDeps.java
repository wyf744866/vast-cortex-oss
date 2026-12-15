package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.vector.service.VectorIndexMetaService;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusIngestPipeline;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import org.springframework.context.ApplicationEventPublisher;

import java.util.function.Consumer;

/**
 * 各 {@link VectorCorpusLifecycle} 共享的基础设施依赖。
 * 由协调器构造一次并传入各语料实例，避免 Lifecycle 构造参数膨胀。
 */
record VectorCorpusLifecycleDeps(
        EmbeddingGateway embeddingGateway,
        VectorIndexMetaService metaRepository,
        VectorStoreSearcher searcher,
        VectorIndexStateHolder stateHolder,
        RagProperties properties,
        VectorStoreJdbcHelper jdbcHelper,
        VectorStoreFactory vectorStoreFactory,
        ApplicationEventPublisher eventPublisher,
        CorpusIngestPipeline documentChunker,
        CorpusRegistry corpusRegistry,
        Consumer<CorpusKey> onRebuildSuccess,
        VectorIngestSupport ingestSupport
) {
}
