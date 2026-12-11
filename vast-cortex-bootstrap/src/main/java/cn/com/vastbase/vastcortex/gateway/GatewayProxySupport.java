package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyAuditSupport;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayRateLimiter;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * chat / inference 网关共用的薄工具：限流入口、Bearer、严格 rewrite model、上游响应透传。
 * 不合并 failover / 流式等差异化路径。
 */
final class GatewayProxySupport {

    static final String CONTENT_TYPE_HEADER = "Content-Type";
    static final String RETRY_AFTER_HEADER = "Retry-After";
    static final String DEFAULT_JSON_CONTENT_TYPE = "application/json";
    static final String AUTH_HEADER = "Authorization";
    static final String BEARER_PREFIX = "Bearer ";

    private GatewayProxySupport() {
    }

    /**
     * 上游多为 uvicorn（vLLM 等）仅 HTTP/1.1；JDK 默认偏好 HTTP/2 会带 {@code Upgrade: h2c}
     * 导致请求体被丢弃，表现为 body Field required / input None。
     */
    static HttpClient newHttpClient(Duration connectTimeout) {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .build();
    }

    static String projectAndRateLimit(HttpServletRequest request,
                                      GatewayRateLimiter rateLimiter,
                                      int rateLimitPerMinute) {
        String project = ApiKeyAuditSupport.projectOf(request);
        rateLimiter.check(project, rateLimitPerMinute);
        return project;
    }

    static void applyBearer(HttpRequest.Builder builder, String apiKey) {
        if (apiKey != null && !apiKey.isBlank()) {
            builder.header(AUTH_HEADER, BEARER_PREFIX + apiKey);
        }
    }

    /**
     * 附加供应商静态出站头；过滤逻辑见 {@link ProviderHeaders#sanitizeForOutbound}。
     */
    static void applyExtraHeaders(HttpRequest.Builder builder, Map<String, String> headers) {
        if (builder == null) {
            return;
        }
        for (Map.Entry<String, String> entry :
                ProviderHeaders.sanitizeForOutbound(headers).entrySet()) {
            builder.header(entry.getKey(), entry.getValue());
        }
    }

    /**
     * 严格要求 JSON object，写入上游 model；{@code bodyNoun} 用于错误文案（如 {@code request body}）。
     */
    static byte[] rewriteModel(ObjectMapper mapper,
                               byte[] raw,
                               String upstreamModel,
                               String bodyNoun) {
        String noun = bodyNoun == null || bodyNoun.isBlank() ? "request body" : bodyNoun;
        if (raw == null || raw.length == 0) {
            throw new VastCortexBadRequestException(noun + " is required");
        }
        try {
            JsonNode node = mapper.readTree(raw);
            if (!node.isObject()) {
                throw new VastCortexBadRequestException(noun + " must be a JSON object");
            }
            ObjectNode obj = (ObjectNode) node;
            if (upstreamModel != null && !upstreamModel.isBlank()) {
                obj.put("model", upstreamModel);
            }
            return mapper.writeValueAsBytes(obj);
        } catch (VastCortexBadRequestException e) {
            throw e;
        } catch (Exception e) {
            throw new VastCortexBadRequestException("invalid " + noun);
        }
    }

    static ResponseEntity<byte[]> passthroughResponse(int status,
                                                      byte[] payload,
                                                      String contentType,
                                                      String retryAfter) {
        byte[] body = payload == null ? new byte[0] : payload;
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status)
                .contentType(resolveMediaType(contentType, DEFAULT_JSON_CONTENT_TYPE));
        if (retryAfter != null && !retryAfter.isBlank()) {
            builder.header(RETRY_AFTER_HEADER, retryAfter);
        }
        return builder.body(body);
    }

    /** 上游 Content-Type 可能畸形；解析失败回落默认值。 */
    static MediaType resolveMediaType(String raw, String fallback) {
        String type = raw;
        if (type == null || type.isBlank()) {
            type = fallback;
        }
        try {
            return MediaType.parseMediaType(type);
        } catch (Exception e) {
            return MediaType.parseMediaType(fallback);
        }
    }

    static String headerOrNull(HttpResponse<?> response, String name) {
        Optional<String> value = response.headers().firstValue(name);
        return value.orElse(null);
    }
}
