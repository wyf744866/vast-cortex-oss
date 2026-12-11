package cn.com.vastbase.vastcortex.rag.config;

import cn.com.vastbase.vastcortex.common.concurrent.TaskExecutorFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 手册 eval 异步执行（仅 {@code vast-cortex.rag.eval.enabled=true}）。
 * 单线程池：READY 低频，串行即可；命名受控、可关闭。
 * <p>
 * {@code @EnableAsync} 由 bootstrap {@code cn.com.vastbase.vastcortex.config.AsyncConfig} 无条件提供，
 * 本类仅注册 eval 专用线程池。
 */
@Configuration
@ConditionalOnProperty(name = "vast-cortex.rag.eval.enabled", havingValue = "true")
public class ManualEvalAsyncConfig {

    public static final String MANUAL_EVAL_EXECUTOR = "manualEvalExecutor";

    private static final int EVAL_POOL_SIZE = 1;
    private static final int EVAL_QUEUE_CAPACITY = 2;
    private static final String EVAL_THREAD_NAME_PREFIX = "manual-eval-";

    @Bean(name = MANUAL_EVAL_EXECUTOR, destroyMethod = "shutdown")
    public ThreadPoolTaskExecutor manualEvalExecutor() {
        return TaskExecutorFactory.create(
                EVAL_POOL_SIZE,
                EVAL_POOL_SIZE,
                EVAL_QUEUE_CAPACITY,
                EVAL_THREAD_NAME_PREFIX);
    }
}
