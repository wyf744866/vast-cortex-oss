package cn.com.vastbase.vastcortex.common.probe.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 探活异步提交：拒绝时只告警，不打穿管理面 HTTP 线程。
 */
public final class ProbeAsyncSupport {

    private static final Logger log = LoggerFactory.getLogger(ProbeAsyncSupport.class);

    private ProbeAsyncSupport() {
    }

    public static void submit(Executor executor, String taskLabel, Runnable task) {
        try {
            executor.execute(wrap(taskLabel, task, null));
        } catch (RejectedExecutionException ex) {
            logRejected(taskLabel, ex);
        }
    }

    /**
     * 全量 sweep 在飞去重：已有同类任务在队列或执行中则跳过，避免 list/Overview 反复入队打满线程池。
     */
    public static void submitExclusive(AtomicBoolean inFlight,
                                       Executor executor,
                                       String taskLabel,
                                       Runnable task) {
        if (!inFlight.compareAndSet(false, true)) {
            log.debug("skip probe sweep already in flight: label={}", taskLabel);
            return;
        }
        try {
            executor.execute(wrap(taskLabel, task, () -> inFlight.set(false)));
        } catch (RejectedExecutionException ex) {
            inFlight.set(false);
            logRejected(taskLabel, ex);
        }
    }

    private static Runnable wrap(String taskLabel, Runnable task, Runnable after) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException ex) {
                log.warn("async probe task failed: label={}, err={}", taskLabel, ex.getMessage());
            } finally {
                if (after != null) {
                    after.run();
                }
            }
        };
    }

    private static void logRejected(String taskLabel, RuntimeException ex) {
        log.warn("probe executor rejected task: label={}, err={}", taskLabel, ex.getMessage());
    }
}
