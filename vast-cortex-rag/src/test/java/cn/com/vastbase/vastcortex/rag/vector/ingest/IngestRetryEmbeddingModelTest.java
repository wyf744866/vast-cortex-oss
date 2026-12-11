package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.common.utils.ThreadUtils;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.BatchingStrategy;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.retry.NonTransientAiException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IngestRetryEmbeddingModelTest {

    @Test
    void successfulEmbedsDoNotSleep() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        when(delegate.embed("a")).thenReturn(new float[]{1f});
        when(delegate.embed("b")).thenReturn(new float[]{2f});
        RecordingSleeper sleeper = new RecordingSleeper();
        IngestRetryEmbeddingModel model = new IngestRetryEmbeddingModel(
                delegate,
                RagProperties.DEFAULT_EMBED_RETRY_MAX_ATTEMPTS,
                RagProperties.DEFAULT_EMBED_RETRY_INITIAL_EXPONENT,
                sleeper);

        assertArrayEquals(new float[]{1f}, model.embed("a"));
        assertArrayEquals(new float[]{2f}, model.embed("b"));
        assertTrue(sleeper.sleptSeconds.isEmpty());
        verify(delegate, times(1)).embed("a");
        verify(delegate, times(1)).embed("b");
    }

    @Test
    void defaultExponentRetriesAfter8Then16Then32Seconds() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        AtomicInteger calls = new AtomicInteger();
        when(delegate.embed("batch")).thenAnswer(invocation -> {
            if (calls.incrementAndGet() < 4) {
                throw new NonTransientAiException("rate limited");
            }
            return new float[]{1f};
        });
        RecordingSleeper sleeper = new RecordingSleeper();
        IngestRetryEmbeddingModel model = new IngestRetryEmbeddingModel(
                delegate,
                RagProperties.DEFAULT_EMBED_RETRY_MAX_ATTEMPTS,
                RagProperties.DEFAULT_EMBED_RETRY_INITIAL_EXPONENT,
                sleeper);

        assertArrayEquals(new float[]{1f}, model.embed("batch"));
        assertEquals(List.of(8L, 16L, 32L), sleeper.sleptSeconds);
        assertEquals(4, calls.get());
    }

    @Test
    void exponentFourStartsWaitAt16Seconds() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        AtomicInteger calls = new AtomicInteger();
        when(delegate.embed("batch")).thenAnswer(invocation -> {
            if (calls.incrementAndGet() < 2) {
                throw new RuntimeException("upstream");
            }
            return new float[]{1f};
        });
        RecordingSleeper sleeper = new RecordingSleeper();
        IngestRetryEmbeddingModel model = new IngestRetryEmbeddingModel(delegate, 4, 4, sleeper);

        assertArrayEquals(new float[]{1f}, model.embed("batch"));
        assertEquals(List.of(16L), sleeper.sleptSeconds);
    }

    @Test
    void interruptDuringBackoffDoesNotRetry() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        when(delegate.embed("batch")).thenThrow(new RuntimeException("upstream"));
        IngestRetryEmbeddingModel.SecondsSleeper sleeper = seconds -> {
            throw new InterruptedException("stopped");
        };
        IngestRetryEmbeddingModel model = new IngestRetryEmbeddingModel(delegate, 4, 3, sleeper);

        try {
            IllegalStateException ex = assertThrows(IllegalStateException.class, () -> model.embed("batch"));
            assertTrue(ex.getMessage().contains("interrupted"));
            assertTrue(Thread.currentThread().isInterrupted());
            verify(delegate, times(1)).embed("batch");
        } finally {
            ThreadUtils.clearInterruptFlag();
        }
    }

    @Test
    void maxAttemptsOneDoesNotRetry() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        when(delegate.embed("batch")).thenThrow(new RuntimeException("upstream"));
        RecordingSleeper sleeper = new RecordingSleeper();
        IngestRetryEmbeddingModel model = new IngestRetryEmbeddingModel(delegate, 1, 3, sleeper);

        assertThrows(RuntimeException.class, () -> model.embed("batch"));
        assertTrue(sleeper.sleptSeconds.isEmpty());
        verify(delegate, times(1)).embed("batch");
    }

    @Test
    void documentBatchEmbedRetriesSameCall() {
        EmbeddingModel delegate = mock(EmbeddingModel.class);
        AtomicInteger calls = new AtomicInteger();
        when(delegate.embed(any(List.class), any(), any())).thenAnswer(invocation -> {
            if (calls.incrementAndGet() < 2) {
                throw new RuntimeException("upstream");
            }
            return List.of(new float[]{1f});
        });
        RecordingSleeper sleeper = new RecordingSleeper();
        IngestRetryEmbeddingModel model = new IngestRetryEmbeddingModel(delegate, 4, 3, sleeper);
        Document doc = Document.builder().text("hello").build();

        List<float[]> out = model.embed(
                List.of(doc),
                EmbeddingOptions.builder().build(),
                mock(BatchingStrategy.class));

        assertEquals(1, out.size());
        assertEquals(List.of(8L), sleeper.sleptSeconds);
        assertEquals(2, calls.get());
    }

    private static final class RecordingSleeper implements IngestRetryEmbeddingModel.SecondsSleeper {
        private final List<Long> sleptSeconds = new ArrayList<>();

        @Override
        public void sleepSeconds(long seconds) {
            sleptSeconds.add(seconds);
        }
    }
}
