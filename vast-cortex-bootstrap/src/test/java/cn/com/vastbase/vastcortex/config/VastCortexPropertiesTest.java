package cn.com.vastbase.vastcortex.config;

import cn.com.vastbase.vastcortex.interceptor.HttpAccessLogConfig;
import cn.com.vastbase.vastcortex.interceptor.HttpAccessLogFilter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 {@code vast-cortex.access-log.sample-rate} 配置绑定与 Filter 注册装配。
 */
class VastCortexPropertiesTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(VastCortexProperties.class)
    static class PropertiesConfig {
    }

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withUserConfiguration(PropertiesConfig.class, HttpAccessLogConfig.class);

    @Test
    void bindsSampleRateFromConfig() {
        runner.withPropertyValues("vast-cortex.access-log.sample-rate=0.5")
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(VastCortexProperties.class);
                    assertThat(ctx.getBean(VastCortexProperties.class).getAccessLog().getSampleRate())
                            .isEqualTo(0.5);
                });
    }

    @Test
    void fallsBackToDefaultRate() {
        runner.run(ctx -> assertThat(ctx.getBean(VastCortexProperties.class).getAccessLog().getSampleRate())
                .isEqualTo(0.1));
    }

    @Test
    void registersFilterBean() {
        runner.run(ctx -> {
            FilterRegistrationBean<?> registration = ctx.getBean(FilterRegistrationBean.class);
            assertThat(registration.getFilter()).isInstanceOf(HttpAccessLogFilter.class);
        });
    }

    @Test
    void clampsSampleRateToUnitInterval() {
        VastCortexProperties.AccessLog accessLog = new VastCortexProperties.AccessLog();
        accessLog.setSampleRate(1.5);
        assertThat(accessLog.getSampleRate()).isEqualTo(1.0);
        accessLog.setSampleRate(-0.1);
        assertThat(accessLog.getSampleRate()).isEqualTo(0.0);
    }
}
