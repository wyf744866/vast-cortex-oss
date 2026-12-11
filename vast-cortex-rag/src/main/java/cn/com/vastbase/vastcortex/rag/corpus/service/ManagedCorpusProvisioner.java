package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * MANAGED 场景库向量表运行期建表 / 删表。
 */
@Component
public class ManagedCorpusProvisioner {

    private static final Logger log = LoggerFactory.getLogger(ManagedCorpusProvisioner.class);

    private final EmbeddingGateway embeddingGateway;
    private final VectorStoreJdbcHelper jdbcHelper;
    private final VectorStoreFactory vectorStoreFactory;

    public ManagedCorpusProvisioner(
            EmbeddingGateway embeddingGateway,
            VectorStoreJdbcHelper jdbcHelper,
            VectorStoreFactory vectorStoreFactory) {
        this.embeddingGateway = embeddingGateway;
        this.jdbcHelper = jdbcHelper;
        this.vectorStoreFactory = vectorStoreFactory;
    }

    public void provisionVectorTable(CorpusKey key) {
        EmbeddingRuntime emb = embeddingGateway.currentRuntime()
                .orElseThrow(() -> new VastCortexLLMUnavailableException(
                        "embedding unavailable; cannot provision vector table for " + key));
        int dims = vectorStoreFactory.resolveEmbeddingDimensions(emb);
        String table = key.vectorTableName();
        if (jdbcHelper.tableExists(VectorStoreFactory.VECTOR_SCHEMA, table)) {
            return;
        }
        vectorStoreFactory.createStore(emb.embeddingModel(), table, dims);
        log.info("Provisioned vector table {}.{} (dimensions={})",
                VectorStoreFactory.VECTOR_SCHEMA, table, dims);
    }

    public void dropVectorTables(CorpusKey key) {
        dropIfExists(key.vectorTableName());
        dropIfExists(key.nextTableName());
        dropIfExists(key.bakTableName());
        dropIndexIfExists(CorpusKey.vectorIndexName(key.vectorTableName()));
        dropIndexIfExists(CorpusKey.vectorIndexName(key.nextTableName()));
        dropIndexIfExists(CorpusKey.vectorIndexName(key.bakTableName()));
    }

    private void dropIfExists(String table) {
        String fqn = VectorStoreFactory.VECTOR_SCHEMA + "." + table;
        jdbcHelper.dropTableIfExists(fqn);
    }

    private void dropIndexIfExists(String index) {
        if (jdbcHelper.indexExists(VectorStoreFactory.VECTOR_SCHEMA, index)) {
            jdbcHelper.jdbcTemplate().execute(
                    "DROP INDEX " + VectorStoreFactory.VECTOR_SCHEMA + "." + index);
        }
    }
}
