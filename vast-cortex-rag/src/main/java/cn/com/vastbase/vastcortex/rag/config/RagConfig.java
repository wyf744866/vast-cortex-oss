package cn.com.vastbase.vastcortex.rag.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * RAG 模块装配入口：启用 {@link RagProperties}。
 * 组件扫描关键 Bean：
 * {@code api.KnowledgeRetrieve} / {@code api.SearchPolicy}（对外契约）、
 * {@code retrieval.HybridKnowledgeRetrieve}（检索编排）、
 * {@code vector.ingest.VectorIndexIngestor}（向量启动 / 重建）、
 * {@code vector.search.VectorStoreSearcher}、
 * {@code vector.support.VectorIndexStateHolder} / {@code vector.repository.VectorIndexMetaRepository}、
 * {@code retrieval.impl.*CorpusRetriever} / {@code corpus.ingest.*}、
 * {@code admin.service.RagIndexAdminServiceImpl}；
 * 可选 {@code eval.*}（{@code vast-cortex.rag.eval.enabled=true}）。
 */
@Configuration
@EnableConfigurationProperties(RagProperties.class)
public class RagConfig {

}
