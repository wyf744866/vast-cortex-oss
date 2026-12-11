package cn.com.vastbase.vastcortex.common.probe.http;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * 探活场景对 {@link HttpUtils} 的薄封装：短超时客户端、状态码 → {@link ProbeStatus}、异常收口。
 */
public final class ProbeHttp {

    /**
     * JDK HttpClient 复用已被服务端关闭的 keep-alive 连接时的典型报错；可安全重试一次。
     */
    private static final String STALE_KEEPALIVE_MARKER = "header parser received no bytes";
    /** 含瞬态 IO 时的最大尝试次数（首次 + 重试）。 */
    private static final int TRANSIENT_IO_MAX_ATTEMPTS = 2;

    private ProbeHttp() {
    }

    /**
     * 探活专用客户端：固定 HTTP/1.1，降低与部分自建上游协商/复用连接时的偶发空响应。
     */
    public static HttpClient createClient() {
        return HttpClient.newBuilder()
                .connectTimeout(ProbeTimeouts.PROBE_CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public static Duration readTimeout() {
        return ProbeTimeouts.PROBE_READ_TIMEOUT;
    }

    /**
     * @return 非 2xx 时的失败状态；2xx 返回 {@code null} 表示继续解析响应体
     */
    public static ProbeStatus failureStatusOrNull(int httpStatus) {
        if (HttpUtils.is2xx(httpStatus)) {
            return null;
        }
        if (HttpUtils.isUnauthorized(httpStatus)) {
            return ProbeStatus.AUTH_FAILED;
        }
        return ProbeStatus.UNREACHABLE;
    }

    public static ProbeAttempt get(HttpClient client,
                                   String url,
                                   Map<String, String> headers,
                                   Function<String, ProbeAttempt> bodyParser) {
        return executeWithTransientRetry(() -> {
            HttpUtils.HttpResult result = HttpUtils.get(client, url, headers, readTimeout());
            return mapResult(result, bodyParser);
        });
    }

    public static ProbeAttempt postJson(HttpClient client,
                                        String url,
                                        String json,
                                        Map<String, String> headers,
                                        Function<String, ProbeAttempt> bodyParser) {
        return executeWithTransientRetry(() -> {
            HttpUtils.HttpResult result = HttpUtils.postJson(
                    client, url, json, headers, readTimeout());
            return mapResult(result, bodyParser);
        });
    }

    private static ProbeAttempt executeWithTransientRetry(ProbeCall call) {
        int attemptsLeft = TRANSIENT_IO_MAX_ATTEMPTS;
        while (true) {
            try {
                return call.run();
            } catch (HttpTimeoutException e) {
                return ProbeAttempt.failure(ProbeStatus.UNREACHABLE, "timeout");
            } catch (IOException e) {
                attemptsLeft--;
                if (attemptsLeft > 0 && isTransientIo(e)) {
                    continue;
                }
                return ProbeAttempt.failure(ProbeStatus.UNREACHABLE, HttpUtils.exceptionMessage(e));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProbeAttempt.failure(ProbeStatus.UNREACHABLE, "interrupted");
            }
        }
    }

    /** 供单测与调用方识别可重试的空响应/断连。 */
    static boolean isTransientIo(IOException e) {
        if (e == null) {
            return false;
        }
        String msg = e.getMessage();
        if (msg == null || msg.isBlank()) {
            return false;
        }
        String lower = msg.toLowerCase(Locale.ROOT);
        if (lower.contains(STALE_KEEPALIVE_MARKER)) {
            return true;
        }
        if (lower.contains("connection reset")) {
            return true;
        }
        return lower.contains("broken pipe");
    }

    private static ProbeAttempt mapResult(HttpUtils.HttpResult result,
                                          Function<String, ProbeAttempt> bodyParser) {
        ProbeStatus mapped = failureStatusOrNull(result.getStatusCode());
        if (mapped != null) {
            return ProbeAttempt.failure(mapped, "HTTP " + result.getStatusCode());
        }
        return bodyParser.apply(result.getBody());
    }

    public static String trimSlash(String baseUrl) {
        return HttpUtils.trimTrailingSlash(baseUrl);
    }

    public static String safeIoMessage(IOException e) {
        return HttpUtils.exceptionMessage(e);
    }

    public static String stringField(Map<?, ?> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        String s = v.toString();
        if (s.isBlank()) {
            return null;
        }
        return s;
    }

    /** 取整型字段；缺失或非数字返回 null。 */
    public static Integer intField(Map<?, ?> map, String key) {
        Object v = map.get(key);
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v instanceof String s) {
            if (s.isBlank()) {
                return null;
            }
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    @FunctionalInterface
    private interface ProbeCall {
        ProbeAttempt run() throws IOException, InterruptedException;
    }
}
