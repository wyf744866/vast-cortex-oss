package cn.com.vastbase.vastcortex.config;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 把模型网关线程池接到 MVC 异步支持上，并把流式拷贝总时长设为异步超时。
 * <p>
 * 由 {@link ModelGatewayExecutorConfiguration} 注册，本身不要加 {@code @Configuration}
 * 或 {@code @Component}。组件扫描按类名字母序处理配置类，挂在本类上的
 * {@code @ConditionalOnBean} 会在 executor 注册前判失败，超时被静默跳过，
 * 流式请求落回 Tomcat 默认 30 秒。{@code @WebMvcTest} 会装载
 * {@link WebMvcConfigurer} 组件，但不会装载只声明 {@code @Bean} 的配置类；
 * 本类不是组件，切片测试不会要求 executor 存在。
 */
class ModelGatewayAsyncMvcConfig implements WebMvcConfigurer {

    private final AsyncTaskExecutor modelGatewayAsyncExecutor;
    private final LlmProperties llmProperties;

    ModelGatewayAsyncMvcConfig(AsyncTaskExecutor modelGatewayAsyncExecutor, LlmProperties llmProperties) {
        this.modelGatewayAsyncExecutor = modelGatewayAsyncExecutor;
        this.llmProperties = llmProperties;
    }

    @Override
    public void configureAsyncSupport(AsyncSupportConfigurer configurer) {
        configurer.setTaskExecutor(modelGatewayAsyncExecutor);
        // 流式拷贝总时长上限（含慢速但活跃的流）；空闲中断由 ModelGatewayProxy 内 watchdog 负责
        configurer.setDefaultTimeout(llmProperties.getStreamMaxDuration().toMillis());
    }
}
