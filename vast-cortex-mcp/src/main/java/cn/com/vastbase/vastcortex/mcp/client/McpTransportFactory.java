package cn.com.vastbase.vastcortex.mcp.client;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.mcp.client.support.McpSdkExceptionTranslator;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 按远程 MCP 登记派生官方 SDK 建连参数。{@code http} 固定 Streamable HTTP，{@code sse} 固定 SSE。
 */
public final class McpTransportFactory {

    public static final Duration CONNECT_TIMEOUT = ProbeTimeouts.PROBE_CONNECT_TIMEOUT;
    public static final String CLIENT_NAME = "vast-cortex";
    public static final String CLIENT_VERSION = "0.1.0";
    private static final String HEADER_AUTHORIZATION = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";

    private McpTransportFactory() {
    }

    public static McpConnectionPlan plan(RemoteMcpEndpoint endpoint, Duration requestTimeout) {
        if (endpoint == null || endpoint.getEndpoint() == null || endpoint.getEndpoint().isBlank()) {
            throw new VastCortexBadRequestException("endpoint is blank");
        }
        if (requestTimeout == null || requestTimeout.isNegative() || requestTimeout.isZero()) {
            throw new VastCortexBadRequestException("mcp request timeout is required");
        }
        String protocol = McpDefaults.protocolOrDefault(endpoint.getProtocol());
        String endpointUrl = endpoint.getEndpoint().trim();
        UrlParts parts = splitEndpoint(endpointUrl);
        Map<String, String> headers = headersOf(endpoint);
        String fingerprint = protocol
                + '\0' + endpointUrl
                + '\0' + nullToEmpty(endpoint.getApiKey())
                + '\0' + nullToEmpty(endpoint.getHeaders())
                + '\0' + requestTimeout.toSeconds();
        return new McpConnectionPlan(
                protocol,
                McpDefaults.PROTOCOL_SSE.equals(protocol),
                endpointUrl,
                parts.base,
                parts.pathAndQuery,
                headers,
                requestTimeout,
                fingerprint);
    }

    public static Map<String, String> headersOf(RemoteMcpEndpoint endpoint) {
        Map<String, String> out = parseHeaders(endpoint == null ? null : endpoint.getHeaders());
        if (endpoint == null) {
            return out;
        }
        String apiKey = endpoint.getApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            out.put(HEADER_AUTHORIZATION, BEARER_PREFIX + apiKey);
        }
        return out;
    }

    public static Map<String, String> parseHeaders(String headersJson) {
        Map<String, String> out = new LinkedHashMap<>();
        if (headersJson == null || headersJson.isBlank()) {
            return out;
        }
        Map<String, Object> parsed = JsonUtils.parseJsonObject(headersJson);
        for (Map.Entry<String, Object> entry : parsed.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            out.put(entry.getKey(), entry.getValue().toString());
        }
        return out;
    }

    static UrlParts splitEndpoint(String raw) {
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(McpSdkExceptionTranslator.MESSAGE_INVALID_URL, e);
        }
        if (uri.getScheme() == null || uri.getRawAuthority() == null || uri.getRawAuthority().isBlank()) {
            throw new IllegalArgumentException(McpSdkExceptionTranslator.MESSAGE_INVALID_URL);
        }
        String path = uri.getRawPath();
        if (path == null || path.isBlank()) {
            path = "/";
        }
        if (uri.getRawQuery() != null && !uri.getRawQuery().isBlank()) {
            path = path + "?" + uri.getRawQuery();
        }
        return new UrlParts(uri.getScheme() + "://" + uri.getRawAuthority(), path);
    }

    private static String nullToEmpty(String value) {
        if (value == null) {
            return "";
        }
        return value;
    }

    static final class UrlParts {
        private final String base;
        private final String pathAndQuery;

        private UrlParts(String base, String pathAndQuery) {
            this.base = base;
            this.pathAndQuery = pathAndQuery;
        }
    }
}
