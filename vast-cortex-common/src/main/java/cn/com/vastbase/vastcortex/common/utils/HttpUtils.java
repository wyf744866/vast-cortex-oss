package cn.com.vastbase.vastcortex.common.utils;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 通用 HTTP 工具（JDK {@link HttpClient}），提供常用 get / post 封装。
 * 不含业务状态映射；探活等场景请再包一层。
 */
public final class HttpUtils {

    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(30);
    private static final String HEADER_CONTENT_TYPE = "Content-Type";
    private static final String CONTENT_TYPE_JSON = "application/json; charset=UTF-8";
    private static final String CONTENT_TYPE_FORM =
            "application/x-www-form-urlencoded; charset=UTF-8";

    private static final HttpClient DEFAULT_CLIENT = newClient(DEFAULT_CONNECT_TIMEOUT);

    private HttpUtils() {
    }

    // -------------------------------------------------------------------------
    // Client
    // -------------------------------------------------------------------------

    public static HttpClient defaultClient() {
        return DEFAULT_CLIENT;
    }

    public static HttpClient newClient() {
        return newClient(DEFAULT_CONNECT_TIMEOUT);
    }

    public static HttpClient newClient(Duration connectTimeout) {
        return newClient(connectTimeout, HttpClient.Redirect.NORMAL);
    }

    public static HttpClient newClient(Duration connectTimeout, HttpClient.Redirect redirect) {
        Duration connect = connectTimeout == null ? DEFAULT_CONNECT_TIMEOUT : connectTimeout;
        HttpClient.Redirect follow = redirect == null ? HttpClient.Redirect.NORMAL : redirect;
        return HttpClient.newBuilder()
                .connectTimeout(connect)
                .followRedirects(follow)
                .build();
    }

    // -------------------------------------------------------------------------
    // GET
    // -------------------------------------------------------------------------

    public static HttpResult get(String url) throws IOException, InterruptedException {
        return get(DEFAULT_CLIENT, url, null, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult get(String url, Map<String, String> headers)
            throws IOException, InterruptedException {
        return get(DEFAULT_CLIENT, url, headers, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult get(String url, Map<String, String> headers, Duration readTimeout)
            throws IOException, InterruptedException {
        return get(DEFAULT_CLIENT, url, headers, readTimeout);
    }

    public static HttpResult get(HttpClient client,
                                 String url,
                                 Map<String, String> headers,
                                 Duration readTimeout)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = newRequestBuilder(url, readTimeout).GET();
        applyHeaders(builder, headers);
        return execute(client, builder.build());
    }

    // -------------------------------------------------------------------------
    // POST
    // -------------------------------------------------------------------------

    public static HttpResult post(String url, String body)
            throws IOException, InterruptedException {
        return post(DEFAULT_CLIENT, url, body, null, null, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult post(String url, String body, Map<String, String> headers)
            throws IOException, InterruptedException {
        return post(DEFAULT_CLIENT, url, body, null, headers, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult postJson(String url, String json)
            throws IOException, InterruptedException {
        return postJson(DEFAULT_CLIENT, url, json, null, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult postJson(String url, String json, Map<String, String> headers)
            throws IOException, InterruptedException {
        return postJson(DEFAULT_CLIENT, url, json, headers, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult postJson(String url,
                                      String json,
                                      Map<String, String> headers,
                                      Duration readTimeout)
            throws IOException, InterruptedException {
        return postJson(DEFAULT_CLIENT, url, json, headers, readTimeout);
    }

    public static HttpResult postJson(HttpClient client,
                                      String url,
                                      String json,
                                      Map<String, String> headers,
                                      Duration readTimeout)
            throws IOException, InterruptedException {
        return post(client, url, json, CONTENT_TYPE_JSON, headers, readTimeout);
    }

    public static HttpResult postForm(String url, String formBody)
            throws IOException, InterruptedException {
        return post(DEFAULT_CLIENT, url, formBody, CONTENT_TYPE_FORM, null, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult post(HttpClient client,
                                  String url,
                                  String body,
                                  String contentType,
                                  Map<String, String> headers,
                                  Duration readTimeout)
            throws IOException, InterruptedException {
        String payload = body == null ? "" : body;
        HttpRequest.Builder builder = newRequestBuilder(url, readTimeout)
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
        if (contentType != null && !contentType.isBlank()) {
            builder.header(HEADER_CONTENT_TYPE, contentType);
        }
        applyHeaders(builder, headers);
        return execute(client, builder.build());
    }

    /**
     * POST 原始字节（如 multipart/form-data）；响应体仍按 UTF-8 字符串读取。
     */
    public static HttpResult postBytes(HttpClient client,
                                       String url,
                                       byte[] body,
                                       String contentType,
                                       Map<String, String> headers,
                                       Duration readTimeout)
            throws IOException, InterruptedException {
        byte[] payload = body == null ? new byte[0] : body;
        HttpRequest.Builder builder = newRequestBuilder(url, readTimeout)
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload));
        if (contentType != null && !contentType.isBlank()) {
            builder.header(HEADER_CONTENT_TYPE, contentType);
        }
        applyHeaders(builder, headers);
        return execute(client, builder.build());
    }

    // -------------------------------------------------------------------------
    // PUT / DELETE
    // -------------------------------------------------------------------------

    public static HttpResult putJson(String url, String json, Map<String, String> headers)
            throws IOException, InterruptedException {
        return putJson(DEFAULT_CLIENT, url, json, headers, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult putJson(HttpClient client,
                                     String url,
                                     String json,
                                     Map<String, String> headers,
                                     Duration readTimeout)
            throws IOException, InterruptedException {
        String payload = json == null ? "" : json;
        HttpRequest.Builder builder = newRequestBuilder(url, readTimeout)
                .header(HEADER_CONTENT_TYPE, CONTENT_TYPE_JSON)
                .PUT(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
        applyHeaders(builder, headers);
        return execute(client, builder.build());
    }

    public static HttpResult delete(String url, Map<String, String> headers)
            throws IOException, InterruptedException {
        return delete(DEFAULT_CLIENT, url, headers, DEFAULT_READ_TIMEOUT);
    }

    public static HttpResult delete(HttpClient client,
                                    String url,
                                    Map<String, String> headers,
                                    Duration readTimeout)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = newRequestBuilder(url, readTimeout).DELETE();
        applyHeaders(builder, headers);
        return execute(client, builder.build());
    }

    // -------------------------------------------------------------------------
    // Low-level / helpers
    // -------------------------------------------------------------------------

    public static HttpResult execute(HttpClient client, HttpRequest request)
            throws IOException, InterruptedException {
        HttpClient httpClient = client == null ? DEFAULT_CLIENT : client;
        HttpResponse<String> response = httpClient.send(
                request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new HttpResult(
                response.statusCode(),
                response.body(),
                copyHeaders(response.headers().map()));
    }

    public static boolean is2xx(int statusCode) {
        return statusCode >= 200 && statusCode < 300;
    }

    public static boolean isUnauthorized(int statusCode) {
        return statusCode == 401 || statusCode == 403;
    }

    /** 去掉末尾多余 {@code /}。 */
    public static String trimTrailingSlash(String url) {
        if (url == null) {
            return null;
        }
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    /** 拼接 base 与 path；path 缺省前导 {@code /} 时自动补上。 */
    public static String joinUrl(String baseUrl, String path) {
        String base = trimTrailingSlash(baseUrl);
        if (path == null || path.isBlank()) {
            return base;
        }
        if (path.startsWith("?") || path.startsWith("/")) {
            return base + path;
        }
        return base + "/" + path;
    }

    public static String exceptionMessage(Throwable ex) {
        if (ex == null) {
            return null;
        }
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return msg;
    }

    private static HttpRequest.Builder newRequestBuilder(String url, Duration readTimeout) {
        Duration timeout = readTimeout == null ? DEFAULT_READ_TIMEOUT : readTimeout;
        return HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(timeout);
    }

    private static void applyHeaders(HttpRequest.Builder builder, Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank()) {
                continue;
            }
            String value = entry.getValue();
            if (value == null) {
                continue;
            }
            builder.header(entry.getKey(), value);
        }
    }

    private static Map<String, String> copyHeaders(Map<String, List<String>> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : raw.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            out.put(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue().get(0));
        }
        return Collections.unmodifiableMap(out);
    }

    /**
     * 同步 HTTP 响应快照（状态码 + 文本 body + 首个响应头）。
     */
    public static final class HttpResult {

        private final int statusCode;
        private final String body;
        private final Map<String, String> headers;

        public HttpResult(int statusCode, String body, Map<String, String> headers) {
            this.statusCode = statusCode;
            this.body = body == null ? "" : body;
            if (headers == null || headers.isEmpty()) {
                this.headers = Map.of();
            } else {
                this.headers = headers;
            }
        }

        public int getStatusCode() {
            return statusCode;
        }

        public String getBody() {
            return body;
        }

        public Map<String, String> getHeaders() {
            return headers;
        }

        public String header(String name) {
            if (name == null || name.isBlank()) {
                return null;
            }
            return headers.get(name.toLowerCase(Locale.ROOT));
        }

        public boolean is2xx() {
            return HttpUtils.is2xx(statusCode);
        }
    }
}
