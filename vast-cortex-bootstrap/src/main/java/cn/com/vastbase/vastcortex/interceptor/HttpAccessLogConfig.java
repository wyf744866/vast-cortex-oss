package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.config.VastCortexProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 注册 {@code /api/*} 访问日志 Filter。
 */
@Configuration
public class HttpAccessLogConfig {

    private static final String API_URL_PATTERN = "/api/*";

    @Bean
    public FilterRegistrationBean<HttpAccessLogFilter> httpAccessLogFilter(VastCortexProperties properties) {
        FilterRegistrationBean<HttpAccessLogFilter> bean = new FilterRegistrationBean<>();
        bean.setFilter(new HttpAccessLogFilter(properties.getAccessLog().getSampleRate()));
        bean.addUrlPatterns(API_URL_PATTERN);
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return bean;
    }
}
