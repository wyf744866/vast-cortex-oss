package cn.com.vastbase.vastcortex.config;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class ModelGatewayExecutorConfiguration {

    public static final String GATEWAY_EXECUTOR_BEAN = "modelGatewayAsyncExecutor";

    @Bean(name = GATEWAY_EXECUTOR_BEAN)
    public AsyncTaskExecutor modelGatewayAsyncExecutor(LlmProperties llmProperties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        int size = llmProperties.getGatewayAsyncPoolSize();
        executor.setCorePoolSize(size);
        executor.setMaxPoolSize(size);
        executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("model-gateway-");
        executor.initialize();
        return executor;
    }

    /**
     * 与 executor 放在同一个配置类里注册。拆到按类名更靠前的配置类上、再用
     * {@code @ConditionalOnBean} 等待 executor，条件会在 Bean 定义注册前失败。
     */
    @Bean
    public WebMvcConfigurer modelGatewayAsyncMvcConfigurer(
            @Qualifier(GATEWAY_EXECUTOR_BEAN) AsyncTaskExecutor modelGatewayAsyncExecutor,
            LlmProperties llmProperties) {
        return new ModelGatewayAsyncMvcConfig(modelGatewayAsyncExecutor, llmProperties);
    }
}
