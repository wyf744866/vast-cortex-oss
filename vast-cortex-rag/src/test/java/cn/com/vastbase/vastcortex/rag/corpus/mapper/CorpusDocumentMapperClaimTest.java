package cn.com.vastbase.vastcortex.rag.corpus.mapper;

import cn.com.vastbase.vastcortex.rag.corpus.CorpusDocumentH2Support;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * claimStatus 条件抢占：非法转换与并发仅一人成功。
 */
class CorpusDocumentMapperClaimTest {

    private CorpusDocumentMapper mapper;

    @BeforeEach
    void setUp() {
        DataSource ds = CorpusDocumentH2Support.dataSource("claim");
        mapper = CorpusDocumentH2Support.mapper(ds);
    }

    @Test
    void claimSucceedsFromAllowedStatus() {
        Long id = insert("demo", "a.md", CorpusDocumentStatus.UPLOADED);
        int updated = mapper.claimStatus(
                id,
                List.of(CorpusDocumentStatus.UPLOADED.name(), CorpusDocumentStatus.ERROR_PARSING.name()),
                CorpusDocumentStatus.PARSING.name(),
                Instant.now());
        assertEquals(1, updated);
        assertEquals(CorpusDocumentStatus.PARSING.name(), mapper.selectById(id).getStatus());
    }

    @Test
    void claimFailsFromDisallowedStatus() {
        Long id = insert("demo", "b.md", CorpusDocumentStatus.INDEXED);
        int updated = mapper.claimStatus(
                id,
                List.of(CorpusDocumentStatus.UPLOADED.name()),
                CorpusDocumentStatus.PARSING.name(),
                Instant.now());
        assertEquals(0, updated);
        assertEquals(CorpusDocumentStatus.INDEXED.name(), mapper.selectById(id).getStatus());
    }

    @Test
    void concurrentClaimOnlyOneWins() throws Exception {
        Long id = insert("demo", "c.md", CorpusDocumentStatus.PARSED);
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        try {
            List<Future<?>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    int n = mapper.claimStatus(
                            id,
                            List.of(
                                    CorpusDocumentStatus.PARSED.name(),
                                    CorpusDocumentStatus.ERROR_INDEXING.name(),
                                    CorpusDocumentStatus.INDEXED.name()),
                            CorpusDocumentStatus.INDEXING.name(),
                            Instant.now());
                    if (n > 0) {
                        wins.incrementAndGet();
                    }
                    return null;
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            for (Future<?> f : futures) {
                f.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, wins.get());
        assertEquals(CorpusDocumentStatus.INDEXING.name(), mapper.selectById(id).getStatus());
    }

    private Long insert(String corpusKey, String path, CorpusDocumentStatus status) {
        Instant now = Instant.now();
        CorpusDocumentRecord row = new CorpusDocumentRecord();
        row.setCorpusKey(corpusKey);
        row.setRelativePath(path);
        row.setFileSize(1L);
        row.setContentHash("abc");
        row.setStatus(status.name());
        row.setUploadedAt(now);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        return row.getId();
    }
}
