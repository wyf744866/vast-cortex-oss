package cn.com.vastbase.vastcortex.rag.eval;

import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualEvalOnReadyListenerTest {

    private static final long EVAL_WAIT_SECONDS = 3L;

    @Test
    void onReadyRunsEvalAndSwallowsFailure() {
        AtomicInteger calls = new AtomicInteger();
        ManualRetrieveEvalService service = new ManualRetrieveEvalService(null, null) {
            @Override
            public ManualEvalReport evaluateDefaultGold() {
                calls.incrementAndGet();
                throw new IllegalStateException("boom");
            }
        };
        ManualEvalOnReadyListener listener = new ManualEvalOnReadyListener(service);
        // 单测无 Spring 代理：@Async 不生效，同步调用即可验证吞异常
        listener.onManualCorpusReady(new ManualCorpusReadyEvent(
                BundledCorpusKeys.MANUAL, ManualCorpusReadyEvent.TRIGGER_STARTUP_REUSE));
        assertEquals(1, calls.get());
    }

    @Test
    void onReadyLogsPassWithoutThrowing() {
        AtomicInteger calls = new AtomicInteger();
        ManualRetrieveEvalService service = new ManualRetrieveEvalService(null, null) {
            @Override
            public ManualEvalReport evaluateDefaultGold() {
                calls.incrementAndGet();
                return new ManualEvalReport(
                        1, 1, 1.0, 0, 0.0,
                        Map.of("reference", new ManualEvalReport.DocTypeCoverage(1, 1)),
                        true, "ok", List.of());
            }
        };
        ManualEvalOnReadyListener listener = new ManualEvalOnReadyListener(service);
        listener.onManualCorpusReady(new ManualCorpusReadyEvent(
                BundledCorpusKeys.MANUAL, ManualCorpusReadyEvent.TRIGGER_REBUILD));
        assertEquals(1, calls.get());
    }

    @Test
    void skipsWhenAlreadyRunning() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        ManualRetrieveEvalService service = new ManualRetrieveEvalService(null, null) {
            @Override
            public ManualEvalReport evaluateDefaultGold() {
                calls.incrementAndGet();
                started.countDown();
                try {
                    assertTrue(release.await(EVAL_WAIT_SECONDS, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return new ManualEvalReport(
                        1, 1, 1.0, 0, 0.0, Map.of(), true, "ok", List.of());
            }
        };
        ManualEvalOnReadyListener listener = new ManualEvalOnReadyListener(service);
        Thread first = new Thread(() -> listener.onManualCorpusReady(new ManualCorpusReadyEvent(
                BundledCorpusKeys.MANUAL, ManualCorpusReadyEvent.TRIGGER_STARTUP_REUSE)));
        first.start();
        assertTrue(started.await(EVAL_WAIT_SECONDS, TimeUnit.SECONDS));
        listener.onManualCorpusReady(new ManualCorpusReadyEvent(
                BundledCorpusKeys.MANUAL, ManualCorpusReadyEvent.TRIGGER_REBUILD));
        release.countDown();
        first.join(TimeUnit.SECONDS.toMillis(EVAL_WAIT_SECONDS));
        assertEquals(1, calls.get());
    }
}
