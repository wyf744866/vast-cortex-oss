package cn.com.vastbase.vastcortex.rag;

import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.gateway.ocr.OcrGateway;
import cn.com.vastbase.vastcortex.llm.registry.ModelRegistry;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.publicapi.service.PublicRagSearchService;
import cn.com.vastbase.vastcortex.rag.retrieval.HybridKnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.vector.ingest.VectorIndexIngestor;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * rag 切片装配测试：组件扫描 {@code cn.com.vastbase.vastcortex.rag} 全部 {@code @Component}/{@code @Service}
 * 能否成袋装好；开源版不预置 BUNDLED {@code rule}/{@code manual}。
 * <p>
 * 防再犯：{@code VectorCorpusLifecycle} 由 {@link VectorIndexIngestor} 构造、不得是组件扫描 Bean。
 * <p>
 * warm-up 关闭 + mock EmbeddingGateway 返回空 Optional：避免 ApplicationRunner start() 触发真实重建/PG JDBC。
 */
@SpringBootTest(classes = RagWiringSliceTest.TestApp.class,
        properties = {
                "vast-cortex.rag.ingest.warm-up-on-startup=false",
                "vast-cortex.rag.vector.backend=pgvector"
        })
class RagWiringSliceTest {

    @SpringBootConfiguration
    @ComponentScan("cn.com.vastbase.vastcortex.rag")
    @MapperScan({"cn.com.vastbase.vastcortex.rag.corpus.mapper", "cn.com.vastbase.vastcortex.rag.vector.mapper",
            "cn.com.vastbase.vastcortex.rag.remote.mapper"})
    static class TestApp {
        @Bean
        DataSource dataSource() {
            DriverManagerDataSource ds = new DriverManagerDataSource(
                    "jdbc:h2:mem:rag_slice_" + System.nanoTime()
                            + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                    "sa",
                    "");
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
            jdbc.execute(
                    "CREATE TABLE IF NOT EXISTS vast_cortex.rag_corpus_definition ("
                            + "corpus_key VARCHAR(31) PRIMARY KEY, "
                            + "display_name VARCHAR(255) NOT NULL, "
                            + "description CLOB, "
                            + "origin VARCHAR(16) NOT NULL, "
                            + "directory_name VARCHAR(255) NOT NULL, "
                            + "filter_keys_json CLOB NOT NULL DEFAULT '[]', "
                            + "chunk_policy_type VARCHAR(32) NOT NULL, "
                            + "chunk_policy_params CLOB, "
                            + "top_k INT NOT NULL DEFAULT 0, "
                            + "document_count INT NOT NULL DEFAULT 0, "
                            + "enabled BOOLEAN NOT NULL DEFAULT TRUE, "
                            + "index_stale BOOLEAN NOT NULL DEFAULT FALSE, "
                            + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                            + "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                        + "created_by VARCHAR(64) NOT NULL DEFAULT 'admin', "
                        + "share_config TEXT)");
            return ds;
        }

        @Bean
        EmbeddingGateway embeddingGateway() {
            return mock(EmbeddingGateway.class);
        }

        @Bean
        OcrGateway ocrGateway() {
            return mock(OcrGateway.class);
        }

        @Bean
        ModelRegistry modelRegistry() {
            return new ModelRegistry();
        }

        @Bean
        LlmCryptoService llmCryptoService() {
            return mock(LlmCryptoService.class);
        }

        @Bean
        ConfigRevisionService configRevisionService() {
            return mock(ConfigRevisionService.class);
        }


        @Bean(name = "connectionProbeExecutor")
        org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor connectionProbeExecutor() {
            return cn.com.vastbase.vastcortex.common.concurrent.TaskExecutorFactory.create(
                    1, 1, 10, "test-probe-");
        }

        @Bean
        SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
            factoryBean.setDataSource(dataSource);
            GlobalConfig globalConfig = GlobalConfigUtils.defaults();
            globalConfig.getDbConfig().setSchema("vast_cortex");
            factoryBean.setGlobalConfig(globalConfig);
            factoryBean.setMapperLocations(new org.springframework.core.io.support.PathMatchingResourcePatternResolver()
                    .getResources("classpath*:/mapper/**/*.xml"));
            return factoryBean.getObject();
        }
    }

    @Autowired
    private VectorIndexIngestor ingestor;

    @Autowired
    private KnowledgeRetrieve knowledgeRetrieve;

    @Autowired
    private PublicRagSearchService publicRagSearchService;

    @Test
    void ragSliceBootsWithoutBundledCorpora() {
        assertFalse(ingestor.registeredCorpora().contains(BundledCorpusKeys.RULE));
        assertFalse(ingestor.registeredCorpora().contains(BundledCorpusKeys.MANUAL));
        // 编排与对外契约也被装配出来
        assertTrue(knowledgeRetrieve instanceof HybridKnowledgeRetrieve);
        assertTrue(publicRagSearchService != null);
    }
}
