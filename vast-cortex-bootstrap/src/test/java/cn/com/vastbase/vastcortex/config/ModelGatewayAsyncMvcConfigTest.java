package cn.com.vastbase.vastcortex.config;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MVC 异步超时取流式拷贝总时长上限（streamMaxDuration），不按 readTimeout+streamIdleTimeout 相加推算。
 */
class ModelGatewayAsyncMvcConfigTest {

    @Test
    void asyncTimeoutEqualsStreamMaxDurationNotReadPlusIdleSum() {
        LlmProperties props = new LlmProperties();
        // 显式取一组「和 ≠ 上限」的值：5m+60s=6m ≠ 30m
        props.setReadTimeout(Duration.ofMinutes(5));
        props.setStreamIdleTimeout(Duration.ofSeconds(60));
        props.setStreamMaxDuration(Duration.ofMinutes(30));

        AtomicLong defaultTimeout = new AtomicLong(-1);
        AsyncSupportConfigurer configurer = new AsyncSupportConfigurer() {
            @Override
            public AsyncSupportConfigurer setDefaultTimeout(long timeout) {
                defaultTimeout.set(timeout);
                return this;
            }
        };
        AsyncTaskExecutor executor = Runnable::run;

        new ModelGatewayAsyncMvcConfig(executor, props).configureAsyncSupport(configurer);

        assertThat(defaultTimeout.get()).isEqualTo(Duration.ofMinutes(30).toMillis());
    }
}
