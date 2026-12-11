package cn.com.vastbase.vastcortex.mcp.client;

import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.spec.McpClientTransport;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;

/**
 * 由登记字段派生的一次建连参数。探活 / tools/call 与 AgentScope 注册共用本对象，
 * 各自创建官方 SDK client，不共享已打开的连接。
 * <p>
 * {@code HttpClientSseClientTransport} 在 MCP SDK 2.1.0 已标废弃，但
 * {@code HttpClientStreamableHttpTransport} 不兼容 2024-11-05 的 HTTP+SSE。
 * 登记 {@code protocol=sse} 仍必须走这个类。
 */
@SuppressWarnings("deprecation")
public final class McpConnectionPlan {

    private final String protocol;
    private final boolean sse;
    private final String endpointUrl;
    private final String baseUrl;
    private final String pathAndQuery;
    private final Map<String, String> headers;
    private final Duration requestTimeout;
    private final String fingerprint;

    McpConnectionPlan(
            String protocol,
            boolean sse,
            String endpointUrl,
            String baseUrl,
            String pathAndQuery,
            Map<String, String> headers,
            Duration requestTimeout,
            String fingerprint) {
        this.protocol = protocol;
        this.sse = sse;
        this.endpointUrl = endpointUrl;
        this.baseUrl = baseUrl;
        this.pathAndQuery = pathAndQuery;
        this.headers = Collections.unmodifiableMap(headers);
        this.requestTimeout = requestTimeout;
        this.fingerprint = fingerprint;
    }

    public String protocol() {
        return protocol;
    }

    public boolean sse() {
        return sse;
    }

    /** 原始登记 URL，供 AgentScope {@code sseTransport}/{@code streamableHttpTransport} 使用。 */
    public String endpointUrl() {
        return endpointUrl;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public String pathAndQuery() {
        return pathAndQuery;
    }

    public Map<String, String> headers() {
        return headers;
    }

    public Duration requestTimeout() {
        return requestTimeout;
    }

    public String fingerprint() {
        return fingerprint;
    }

    /**
     * 按登记 protocol 建官方 transport：sse → SSE，其它（已校验的 http）→ Streamable HTTP。
     */
    public McpClientTransport createTransport(
            HttpClient.Builder httpBuilder, McpSyncHttpClientRequestCustomizer customizer) {
        if (sse) {
            return HttpClientSseClientTransport.builder(baseUrl)
                    .sseEndpoint(pathAndQuery)
                    .connectTimeout(McpTransportFactory.CONNECT_TIMEOUT)
                    .clientBuilder(httpBuilder).addHttpRequestCustomizer(customizer)
                    .build();
        }
        return HttpClientStreamableHttpTransport.builder(baseUrl)
                .endpoint(pathAndQuery)
                .connectTimeout(McpTransportFactory.CONNECT_TIMEOUT)
                .openConnectionOnStartup(false)
                .resumableStreams(false)
                .clientBuilder(httpBuilder).addHttpRequestCustomizer(customizer)
                .build();
    }
}
