package cn.com.vastbase.vastcortex.rag.vector.ingest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.BatchingStrategy;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * ingest 写入用 {@link EmbeddingModel} 包装器：成功路径直接委托、不插入等待；
 * 失败时按 {@code 2^(k+n-1)} 秒退避后重试同一调用。不按 429 / 异常类型过滤。
 */
final class IngestRetryEmbeddingModel implements EmbeddingModel {

    private static final Logger log = LoggerFactory.getLogger(IngestRetryEmbeddingModel.class);
    private static final String INTERRUPTED_MESSAGE = "ingest embedding interrupted";

    @FunctionalInterface
    interface SecondsSleeper {
        void sleepSeconds(long seconds) throws InterruptedException;
    }

    private static final SecondsSleeper SYSTEM_SLEEPER = seconds -> TimeUnit.SECONDS.sleep(seconds);

    private final EmbeddingModel delegate;
    private final int maxAttempts;
    private final int initialExponent;
    private final SecondsSleeper sleeper;

    IngestRetryEmbeddingModel(EmbeddingModel delegate, int maxAttempts, int initialExponent) {
        this(delegate, maxAttempts, initialExponent, SYSTEM_SLEEPER);
    }

    IngestRetryEmbeddingModel(EmbeddingModel delegate,
                              int maxAttempts,
                              int initialExponent,
                              SecondsSleeper sleeper) {
        this.delegate = delegate;
        this.maxAttempts = maxAttempts;
        this.initialExponent = initialExponent;
        this.sleeper = sleeper;
    }

    @Override
    public float[] embed(String text) {
        return executeWithRetry(() -> delegate.embed(text));
    }

    @Override
    public float[] embed(Document document) {
        return executeWithRetry(() -> delegate.embed(document));
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        return executeWithRetry(() -> delegate.embed(texts));
    }

    @Override
    public List<float[]> embed(List<Document> documents, EmbeddingOptions options, BatchingStrategy batchingStrategy) {
        return executeWithRetry(() -> delegate.embed(documents, options, batchingStrategy));
    }

    @Override
    public EmbeddingResponse embedForResponse(List<String> texts) {
        return executeWithRetry(() -> delegate.embedForResponse(texts));
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        return executeWithRetry(() -> delegate.call(request));
    }

    @Override
    public int dimensions() {
        return delegate.dimensions();
    }

    private <T> T executeWithRetry(Supplier<T> action) {
        int attempt = 1;
        while (true) {
            try {
                return action.get();
            } catch (Exception e) {
                if (interrupted(e)) {
                    Thread.currentThread().interrupt();
                    throw wrapInterrupted(e);
                }
                if (attempt >= maxAttempts) {
                    throw propagate(e);
                }
                long waitSeconds = 1L << (initialExponent + attempt - 1);
                log.warn("ingest embedding failed (attempt {}/{}), retry in {}s: {}",
                        attempt, maxAttempts, waitSeconds, e.toString());
                try {
                    sleeper.sleepSeconds(waitSeconds);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw wrapInterrupted(ie);
                }
                attempt++;
            }
        }
    }

    private static boolean interrupted(Exception e) {
        if (Thread.currentThread().isInterrupted()) {
            return true;
        }
        Throwable cursor = e;
        while (cursor != null) {
            if (cursor instanceof InterruptedException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static RuntimeException wrapInterrupted(Exception e) {
        return new IllegalStateException(INTERRUPTED_MESSAGE, e);
    }

    private static RuntimeException propagate(Exception e) {
        if (e instanceof RuntimeException) {
            return (RuntimeException) e;
        }
        return new IllegalStateException(e);
    }
}
