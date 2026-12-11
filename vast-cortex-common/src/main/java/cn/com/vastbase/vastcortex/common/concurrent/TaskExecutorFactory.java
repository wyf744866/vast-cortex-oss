package cn.com.vastbase.vastcortex.common.concurrent;

import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * {@link ThreadPoolTaskExecutor} 统一装配，供各模块异步配置复用。
 */
public final class TaskExecutorFactory {

    private static final int DEFAULT_AWAIT_TERMINATION_SECONDS = 60;

    private TaskExecutorFactory() {
    }

    public static ThreadPoolTaskExecutor create(
            int corePoolSize,
            int maxPoolSize,
            int queueCapacity,
            String threadNamePrefix) {
        return create(corePoolSize, maxPoolSize, queueCapacity, threadNamePrefix,
                DEFAULT_AWAIT_TERMINATION_SECONDS);
    }

    public static ThreadPoolTaskExecutor create(
            int corePoolSize,
            int maxPoolSize,
            int queueCapacity,
            String threadNamePrefix,
            int awaitTerminationSeconds) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(Math.max(0, awaitTerminationSeconds));
        executor.initialize();
        return executor;
    }
}
