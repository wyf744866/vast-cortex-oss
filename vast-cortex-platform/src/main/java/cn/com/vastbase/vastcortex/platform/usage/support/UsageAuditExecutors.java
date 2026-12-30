package cn.com.vastbase.vastcortex.platform.usage.support;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 用量审计异步写入池：有界队列，满则丢弃并 warn，绝不回压网关 / SSE 主链路。
 */
@Component
public class UsageAuditExecutors {

    private static final Logger logger = LoggerFactory.getLogger(UsageAuditExecutors.class);

    public static final String BEAN_NAME = "usageAuditExecutor";

    private static final int CORE_POOL_SIZE = 2;
    private static final int MAX_POOL_SIZE = 4;
    private static final int QUEUE_CAPACITY = 2000;
    private static final long KEEP_ALIVE_SECONDS = 60L;
    private static final long SHUTDOWN_WAIT_SECONDS = 5L;
    private static final String THREAD_NAME_PREFIX = "usage-audit-writer-";

    private final ThreadPoolExecutor executor;

    public UsageAuditExecutors() {
        this.executor = new ThreadPoolExecutor(
                CORE_POOL_SIZE,
                MAX_POOL_SIZE,
                KEEP_ALIVE_SECONDS,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                new NamedThreadFactory(THREAD_NAME_PREFIX),
                new DiscardAndWarnPolicy());
        this.executor.allowCoreThreadTimeOut(true);
    }

    /**
     * 提交审计任务。队列满或已停机时丢弃并记 warn，不向调用方抛拒绝异常。
     */
    public void execute(Runnable task) {
        if (task == null) {
            return;
        }
        try {
            executor.execute(task);
        } catch (RuntimeException e) {
            logger.warn("usage audit enqueue failed: {}", e.toString());
        }
    }

    ThreadPoolExecutor executor() {
        return executor;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static final class DiscardAndWarnPolicy implements RejectedExecutionHandler {

        @Override
        public void rejectedExecution(Runnable r, ThreadPoolExecutor executor) {
            logger.warn("usage audit queue full or shutting down, discard record");
        }
    }

    private static final class NamedThreadFactory implements ThreadFactory {

        private final String prefix;
        private final AtomicInteger seq = new AtomicInteger(1);

        private NamedThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(Runnable r) {
            Thread thread = new Thread(r, prefix + seq.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        }
    }
}
