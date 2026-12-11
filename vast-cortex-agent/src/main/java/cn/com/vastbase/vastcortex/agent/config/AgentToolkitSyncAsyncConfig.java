package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.common.concurrent.TaskExecutorFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Agent toolkit 热同步专用线程池（监听 {@code CorpusRegistryChangedEvent}）。
 */
@Configuration
public class AgentToolkitSyncAsyncConfig {

    public static final String CORPUS_TOOLKIT_SYNC_EXECUTOR = "corpusToolkitSyncExecutor";

    private static final int TOOLKIT_SYNC_CORE_POOL_SIZE = 2;
    private static final int TOOLKIT_SYNC_MAX_POOL_SIZE = 4;
    private static final int TOOLKIT_SYNC_QUEUE_CAPACITY = 64;
    private static final String TOOLKIT_SYNC_THREAD_NAME_PREFIX = "corpus-toolkit-sync-";

    @Bean(name = CORPUS_TOOLKIT_SYNC_EXECUTOR, destroyMethod = "shutdown")
    public ThreadPoolTaskExecutor corpusToolkitSyncExecutor() {
        return TaskExecutorFactory.create(
                TOOLKIT_SYNC_CORE_POOL_SIZE,
                TOOLKIT_SYNC_MAX_POOL_SIZE,
                TOOLKIT_SYNC_QUEUE_CAPACITY,
                TOOLKIT_SYNC_THREAD_NAME_PREFIX);
    }
}
