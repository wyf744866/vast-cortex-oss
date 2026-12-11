package cn.com.vastbase.vastcortex.rag.integration;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.api.SearchPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandbookSearchToolTest {

    @Test
    void bindsVersionPerInstance() {
        KnowledgeRetrieve retrieve = new KnowledgeRetrieve() {
            @Override
            public List<RetrievalHitItem> searchHits(KnowledgeQuery query, SearchPolicy policy) {
                String version = query.filters().getOrDefault("target_version", "");
                return List.of(new RetrievalHitItem(
                        "v=" + version + ";q=" + query.text(), null, RetrievalSource.VECTOR));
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
        HandbookSearchTool t309 = new HandbookSearchTool(retrieve, "3.0.9");
        HandbookSearchTool t215 = new HandbookSearchTool(retrieve, "2.2.15");
        assertTrue(t309.searchVastbaseManual("idx").contains("v=3.0.9"));
        assertTrue(t215.searchVastbaseManual("idx").contains("v=2.2.15"));
    }

    @Test
    void concurrentVersionsStayIsolated() throws Exception {
        KnowledgeRetrieve manuals = new KnowledgeRetrieve() {
            @Override
            public List<RetrievalHitItem> searchHits(KnowledgeQuery query, SearchPolicy policy) {
                return List.of(new RetrievalHitItem(
                        query.filters().getOrDefault("target_version", ""), null, RetrievalSource.VECTOR));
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
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            String version = (i % 2 == 0) ? "3.0.9" : "2.2.15";
            tasks.add(() -> new HandbookSearchTool(manuals, version).searchVastbaseManual("x"));
        }
        List<Future<String>> futures = pool.invokeAll(tasks);
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        int v309 = 0;
        int v215 = 0;
        for (Future<String> f : futures) {
            String body = f.get();
            if (body.contains("3.0.9")) {
                v309++;
            }
            if (body.contains("2.2.15")) {
                v215++;
            }
        }
        assertEquals(20, v309);
        assertEquals(20, v215);
    }

    @Test
    void blankVersionFallsBackToLatestVersionInSingleSearch() {
        List<String> seen = new ArrayList<>();
        String out = new HandbookSearchTool(recordingRetrieve(seen), "").searchVastbaseManual("x");
        assertEquals(List.of("3.0.9"), seen);
        assertTrue(out.contains("[3.0.9]"));
        assertTrue(out.contains("body-3.0.9"));
    }

    @Test
    void exactVersionStillSearchesThatVersionOnly() {
        List<String> seen = new ArrayList<>();
        String out = new HandbookSearchTool(recordingRetrieve(seen), "3.0.8").searchVastbaseManual("x");
        assertEquals(List.of("3.0.8"), seen);
        assertTrue(out.contains("body-3.0.8"));
    }

    @Test
    void unmatchedVersionUsesNearestIngestedVersion() {
        assertEquals("3.0.9", HandbookSearchTool.resolveEffectiveVersion("3.0.10"));
        assertEquals("3.0.8", HandbookSearchTool.resolveEffectiveVersion("3.0.7"));
        assertEquals("2.2.15", HandbookSearchTool.resolveEffectiveVersion("2.2.14"));
        assertEquals("3.0.9", HandbookSearchTool.resolveEffectiveVersion("15"));
        assertEquals("3.0.9", HandbookSearchTool.resolveEffectiveVersion("v3.0.10"));
        assertEquals("3.0.9", HandbookSearchTool.resolveEffectiveVersion(""));
        assertEquals("3.0.9", HandbookSearchTool.resolveEffectiveVersion(null));
        assertEquals("3.0.9", HandbookSearchTool.resolveEffectiveVersion("not-a-version"));
        assertEquals("2.2.15", HandbookSearchTool.resolveEffectiveVersion("2.2.15"));
    }

    @Test
    void unmatchedVersionSearchesNearestOnlyOnce() {
        List<String> seen = new ArrayList<>();
        String out = new HandbookSearchTool(recordingRetrieve(seen), "3.0.10").searchVastbaseManual("x");
        assertEquals(List.of("3.0.9"), seen);
        assertTrue(out.contains("[3.0.9]"));
        assertTrue(out.contains("body-3.0.9"));
    }

    private static KnowledgeRetrieve recordingRetrieve(List<String> seen) {
        return new KnowledgeRetrieve() {
            @Override
            public List<RetrievalHitItem> searchHits(KnowledgeQuery query, SearchPolicy policy) {
                String version = query.filters().getOrDefault("target_version", "");
                seen.add(version);
                return List.of(new RetrievalHitItem("body-" + version, null, RetrievalSource.VECTOR));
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
    }
}
