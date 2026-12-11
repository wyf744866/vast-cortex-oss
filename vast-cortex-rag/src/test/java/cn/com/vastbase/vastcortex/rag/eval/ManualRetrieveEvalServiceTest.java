package cn.com.vastbase.vastcortex.rag.eval;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.api.SearchPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualRetrieveEvalServiceTest {

    @Test
    void evaluateUsesSearchManualAndScoresHits() {
        KnowledgeRetrieve retrieve = new KnowledgeRetrieve() {
            @Override
            public List<RetrievalHitItem> searchHits(KnowledgeQuery query, SearchPolicy policy) {
                String version = query.filters().getOrDefault("target_version", "");
                if ("v".equals(version) && query.text().contains("AGGREGATE")) {
                    return List.of(new RetrievalHitItem(
                            "doc about PG_AGGREGATE", null, RetrievalSource.VECTOR));
                }
                return List.of();
            }

            @Override
            public boolean isAvailable(CorpusKey corpus) {
                return true;
            }

            @Override
            public List<CorpusKey> registeredCorpora() {
                return List.of();
            }
        };
        ManualRetrieveEvalService service = new ManualRetrieveEvalService(retrieve, new ObjectMapper());
        ManualEvalReport report = service.evaluate(List.of(
                new ManualEvalGoldCase("1", "PG_AGGREGATE", "v", "reference", List.of("PG_AGGREGATE")),
                new ManualEvalGoldCase("2", "missing", "v", "reference", List.of("NOPE"))));
        assertEquals(2, report.total());
        assertEquals(1, report.hits());
        assertEquals(0.5, report.hitRate(), 1e-9);
        assertTrue(report.cases().get(0).hit());
        assertEquals(List.of("PG_AGGREGATE"), report.cases().get(0).matchedExpect());
    }
}
