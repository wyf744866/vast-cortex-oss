package cn.com.vastbase.vastcortex.config;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 组件扫描只装载 {@link ModelGatewayExecutorConfiguration} 时，MVC 异步配置必须一起进来。
 * 拆成带 {@code @ConditionalOnBean} 的配置类会按类名字母序被静默跳过，流式超时落回 Tomcat 30 秒。
 */
class ModelGatewayAsyncMvcConfigAssemblyTest {

    private static final Duration CONFIGURED_STREAM_MAX_DURATION = Duration.ofMinutes(45);

    @Configuration
    @EnableConfigurationProperties(LlmProperties.class)
    @ComponentScan(
            basePackageClasses = ModelGatewayExecutorConfiguration.class,
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(
                    type = FilterType.ASSIGNABLE_TYPE,
                    classes = ModelGatewayExecutorConfiguration.class))
    static class GatewayScan {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(GatewayScan.class)
            .withPropertyValues(
                    "vast-cortex.llm.stream-max-duration=45m",
                    "vast-cortex.llm.gateway-async-pool-size=1");

    @Test
    void componentScanRegistersAsyncMvcConfigurerUsingStreamMaxDuration() {
        runner.run(ctx -> {
            assertThat(ctx).hasBean(ModelGatewayExecutorConfiguration.GATEWAY_EXECUTOR_BEAN);
            assertThat(ctx).hasSingleBean(ModelGatewayAsyncMvcConfig.class);

            AsyncTaskExecutor executor = ctx.getBean(
                    ModelGatewayExecutorConfiguration.GATEWAY_EXECUTOR_BEAN, AsyncTaskExecutor.class);
            WebMvcConfigurer mvc = ctx.getBean(ModelGatewayAsyncMvcConfig.class);

            AtomicLong defaultTimeout = new AtomicLong(-1);
            AtomicReference<AsyncTaskExecutor> taskExecutor = new AtomicReference<>();
            AsyncSupportConfigurer configurer = new AsyncSupportConfigurer() {
                @Override
                public AsyncSupportConfigurer setDefaultTimeout(long timeout) {
                    defaultTimeout.set(timeout);
                    return this;
                }

                @Override
                public AsyncSupportConfigurer setTaskExecutor(AsyncTaskExecutor executor) {
                    taskExecutor.set(executor);
                    return this;
                }
            };
            mvc.configureAsyncSupport(configurer);

            assertThat(defaultTimeout.get()).isEqualTo(CONFIGURED_STREAM_MAX_DURATION.toMillis());
            assertThat(taskExecutor.get()).isSameAs(executor);
        });
    }
}
