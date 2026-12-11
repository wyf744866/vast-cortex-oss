package cn.com.vastbase.vastcortex.config;

import cn.com.vastbase.vastcortex.common.concurrent.TaskExecutorFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 远程连接探活专用线程池。
 */
@Configuration
public class ConnectionProbeExecutorConfig {

    public static final String BEAN_NAME = "connectionProbeExecutor";

    /**
     * 小队列 + 较大 max：有界队列未满时 ThreadPoolExecutor 不会扩到 max，
     * 队列过大则 max 形同虚设；探活偏短任务，优先扩线程而非堆长队。
     */
    private static final int CORE_POOL_SIZE = 2;
    private static final int MAX_POOL_SIZE = 8;
    private static final int QUEUE_CAPACITY = 2;
    private static final String THREAD_NAME_PREFIX = "conn-probe-";

    @Bean(name = BEAN_NAME)
    public ThreadPoolTaskExecutor connectionProbeExecutor() {
        return TaskExecutorFactory.create(
                CORE_POOL_SIZE, MAX_POOL_SIZE, QUEUE_CAPACITY, THREAD_NAME_PREFIX);
    }
}
