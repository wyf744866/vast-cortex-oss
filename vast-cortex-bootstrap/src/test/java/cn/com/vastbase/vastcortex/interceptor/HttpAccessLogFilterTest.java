package cn.com.vastbase.vastcortex.interceptor;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 访问日志采样：{@code status >= 400} 100% 打印；2xx/3xx 按采样率命中才打；
 * 每个请求只打一条出口日志（不再有入口 request 日志）。
 */
class HttpAccessLogFilterTest {

    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void captureLogs() {
        logger = (Logger) LoggerFactory.getLogger(HttpAccessLogFilter.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.INFO);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
    }

    @Test
    void sampledWhenRateIsOneAndStatusIs2xx() throws Exception {
        HttpAccessLogFilter filter = new HttpAccessLogFilter(1.0);

        filter.doFilter(apiRequest(), response(200), noopChain());

        assertThat(messages()).hasSize(1)
                .first()
                .satisfies(msg -> {
                    assertThat(msg).startsWith("http access: trace_id=");
                    assertThat(msg).contains("method=GET");
                    assertThat(msg).contains("uri=/api/v1/ping");
                    assertThat(msg).contains("status=200");
                    assertThat(msg).contains("cost_ms=");
                });
    }

    @Test
    void skippedWhenRateIsZeroAndStatusIs2xx() throws Exception {
        HttpAccessLogFilter filter = new HttpAccessLogFilter(0.0);

        filter.doFilter(apiRequest(), response(200), noopChain());

        assertThat(messages()).isEmpty();
    }

    @Test
    void alwaysLoggedWhenStatusIs4xx() throws Exception {
        HttpAccessLogFilter filter = new HttpAccessLogFilter(0.0);

        filter.doFilter(apiRequest(), response(404), noopChain());

        assertThat(messages()).hasSize(1);
        assertThat(messages().get(0)).contains("status=404");
    }

    @Test
    void alwaysLoggedWhenStatusIs5xx() throws Exception {
        HttpAccessLogFilter filter = new HttpAccessLogFilter(0.0);

        filter.doFilter(apiRequest(), response(500), noopChain());

        assertThat(messages()).hasSize(1);
        assertThat(messages().get(0)).contains("status=500");
    }

    @Test
    void nonApiPathIsNotLogged() throws Exception {
        HttpAccessLogFilter filter = new HttpAccessLogFilter(1.0);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/static/app.js");

        filter.doFilter(request, response(200), noopChain());

        assertThat(messages()).isEmpty();
    }

    @Test
    void projectFieldIncludedWhenPresent() throws Exception {
        HttpAccessLogFilter filter = new HttpAccessLogFilter(1.0);
        MockHttpServletRequest request = apiRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "demo-project");

        filter.doFilter(request, response(200), noopChain());

        assertThat(messages()).hasSize(1);
        assertThat(messages().get(0)).contains("project=demo-project");
    }

    private List<String> messages() {
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    private static MockHttpServletRequest apiRequest() {
        return new MockHttpServletRequest("GET", "/api/v1/ping");
    }

    private static MockHttpServletResponse response(int status) {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(status);
        return response;
    }

    private static FilterChain noopChain() {
        return (request, response) -> {
        };
    }
}
