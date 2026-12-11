package cn.com.vastbase.vastcortex.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 应用级异步基础设施：启用 Spring {@code @Async} 代理。
 * <p>
 * 各模块自行注册专用 {@link org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor}
 * Bean，并通过 {@code @Async("executorBeanName")} 引用，避免与可选功能（如 RAG eval）的条件配置耦合。
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
