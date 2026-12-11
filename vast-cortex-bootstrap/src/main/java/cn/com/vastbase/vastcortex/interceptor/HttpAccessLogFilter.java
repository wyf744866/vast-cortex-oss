package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.common.logging.BizLogs;
import cn.com.vastbase.vastcortex.common.utils.IdUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.ThreadLocalRandom;

/**
 * {@code /api/**} 与模型网关 {@code /v1/**} 访问日志：仅在出口打一条（含 method/uri/status/cost）。
 * 异常调用（{@code status >= 400}）100% 打印；成功请求按采样率 {@code sampleRate} 命中才打。
 * 同一请求用 {@code trace_id} 关联；业务 API Key 鉴权后带 {@code project}（Key 的项目名）。
 * 不打请求/响应 body。
 */
public class HttpAccessLogFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(HttpAccessLogFilter.class);
    private static final String API_PATH_PREFIX = "/api/";
    private static final String MODEL_GATEWAY_PATH_PREFIX = "/v1/";
    private static final String TRACE_ID_HEADER = "X-Trace-Id";
    private static final int TRACE_ID_MAX_CHARS = 64;
    private static final int ERROR_STATUS_THRESHOLD = 400;

    private final double sampleRate;

    public HttpAccessLogFilter(double sampleRate) {
        this.sampleRate = Math.max(0.0, Math.min(1.0, sampleRate));
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        return !isApiPath(request);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        String traceId = resolveTraceId(request);
        response.setHeader(TRACE_ID_HEADER, traceId);
        String previousTraceId = MDC.get(BizLogs.TRACE_ID);
        MDC.put(BizLogs.TRACE_ID, traceId);
        try {
            long startMs = System.currentTimeMillis();
            try {
                filterChain.doFilter(request, response);
            } finally {
                logAccess(request, response, traceId, startMs);
            }
        } finally {
            restoreTraceId(previousTraceId);
            ApiKeyAuditSupport.clearMdc();
        }
    }

    private void logAccess(HttpServletRequest request,
                           HttpServletResponse response,
                           String traceId,
                           long startMs) {
        int status = response.getStatus();
        if (!shouldLog(status)) {
            return;
        }
        String project = ApiKeyAuditSupport.projectOf(request);
        if (project == null) {
            log.info("http access: trace_id={}, method={}, uri={}, status={}, cost_ms={}",
                    traceId,
                    request.getMethod(),
                    requestUri(request),
                    status,
                    System.currentTimeMillis() - startMs);
            return;
        }
        log.info("http access: trace_id={}, project={}, method={}, uri={}, status={}, cost_ms={}",
                traceId,
                project,
                request.getMethod(),
                requestUri(request),
                status,
                System.currentTimeMillis() - startMs);
    }

    /** 异常调用（>= 400）必打；成功请求按采样率命中才打。 */
    private boolean shouldLog(int status) {
        if (status >= ERROR_STATUS_THRESHOLD) {
            return true;
        }
        return ThreadLocalRandom.current().nextDouble() < sampleRate;
    }

    public static String requestUri(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String query = request.getQueryString();
        if (query == null || query.isBlank()) {
            return uri;
        }
        return uri + "?" + query;
    }

    private static String resolveTraceId(HttpServletRequest request) {
        String presented = request.getHeader(TRACE_ID_HEADER);
        if (isSafeTraceId(presented)) {
            return presented.trim();
        }
        return IdUtils.newId();
    }

    private static boolean isSafeTraceId(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > TRACE_ID_MAX_CHARS) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static void restoreTraceId(String previousTraceId) {
        if (previousTraceId != null) {
            MDC.put(BizLogs.TRACE_ID, previousTraceId);
        } else {
            MDC.remove(BizLogs.TRACE_ID);
        }
    }

    private static boolean isApiPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            uri = uri.substring(context.length());
        }
        return uri.startsWith(API_PATH_PREFIX) || uri.startsWith(MODEL_GATEWAY_PATH_PREFIX);
    }
}
