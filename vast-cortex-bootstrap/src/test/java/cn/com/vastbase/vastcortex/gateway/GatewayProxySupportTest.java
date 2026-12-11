package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayProxySupportTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void rewriteModelRejectsArrayBody() {
        assertThatThrownBy(() -> GatewayProxySupport.rewriteModel(
                mapper, "[1,2]".getBytes(StandardCharsets.UTF_8), "m", "request body"))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("JSON object");
    }

    @Test
    void passthroughKeepsRetryAfterAndContentType() {
        ResponseEntity<byte[]> response = GatewayProxySupport.passthroughResponse(
                429, "{\"e\":1}".getBytes(StandardCharsets.UTF_8),
                "application/problem+json", "7");
        assertThat(response.getStatusCode().value()).isEqualTo(429);
        assertThat(response.getHeaders().getFirst(GatewayProxySupport.RETRY_AFTER_HEADER)).isEqualTo("7");
        assertThat(response.getHeaders().getContentType().toString()).contains("application/problem+json");
    }

    @Test
    void resolveMediaTypeFallsBackOnGarbage() {
        assertThat(GatewayProxySupport.resolveMediaType("<<<", "application/json").toString())
                .isEqualTo("application/json");
    }

    @Test
    void newHttpClientForcesHttp11() {
        HttpClient client = GatewayProxySupport.newHttpClient(Duration.ofSeconds(1));
        assertThat(client.version()).isEqualTo(HttpClient.Version.HTTP_1_1);
    }

    @Test
    void applyExtraHeadersSkipsAuthorizationAndAddsUserId() {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://example.test/v1"))
                .GET();
        GatewayProxySupport.applyBearer(builder, "sk");
        GatewayProxySupport.applyExtraHeaders(builder, Map.of(
                "Authorization", "Bearer forged",
                "User-ID", "xxx"));
        HttpRequest request = builder.build();
        assertThat(request.headers().firstValue("Authorization")).contains("Bearer sk");
        assertThat(request.headers().firstValue("User-ID")).contains("xxx");
    }

    @Test
    void applyExtraHeadersSkipsContentType() {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://example.test/v1"))
                .header(GatewayProxySupport.CONTENT_TYPE_HEADER, GatewayProxySupport.DEFAULT_JSON_CONTENT_TYPE)
                .GET();
        GatewayProxySupport.applyExtraHeaders(builder, Map.of(
                "Content-Type", "application/json;charset=utf-8",
                "User-ID", "xxx"));
        HttpRequest request = builder.build();
        assertThat(request.headers().allValues(GatewayProxySupport.CONTENT_TYPE_HEADER))
                .containsExactly(GatewayProxySupport.DEFAULT_JSON_CONTENT_TYPE);
        assertThat(request.headers().firstValue("User-ID")).contains("xxx");
    }
}
