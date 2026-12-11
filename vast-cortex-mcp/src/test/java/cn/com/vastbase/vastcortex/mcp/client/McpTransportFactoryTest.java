package cn.com.vastbase.vastcortex.mcp.client;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpTransportFactoryTest {

    @Test
    void httpPlansStreamableHttpAndKeepsPath() {
        RemoteMcpEndpoint endpoint = endpoint("http", "https://mcp.example/tools?k=1", "sk");
        McpConnectionPlan plan = McpTransportFactory.plan(endpoint, Duration.ofSeconds(30));
        assertEquals(McpDefaults.PROTOCOL_HTTP, plan.protocol());
        assertFalse(plan.sse());
        assertEquals("https://mcp.example", plan.baseUrl());
        assertEquals("/tools?k=1", plan.pathAndQuery());
        assertEquals("Bearer sk", plan.headers().get("Authorization"));
        assertEquals("v", plan.headers().get("X-Trace"));
    }

    @Test
    void ssePlansSseTransport() {
        RemoteMcpEndpoint endpoint = endpoint("sse", "http://127.0.0.1:9/sse", null);
        McpConnectionPlan plan = McpTransportFactory.plan(endpoint, Duration.ofSeconds(10));
        assertTrue(plan.sse());
        assertEquals("/sse", plan.pathAndQuery());
        assertFalse(plan.headers().containsKey("Authorization"));
    }

    @Test
    void stdioRejected() {
        RemoteMcpEndpoint endpoint = endpoint("stdio", "http://127.0.0.1/mcp", null);
        assertThrows(
                VastCortexBadRequestException.class,
                () -> McpTransportFactory.plan(endpoint, Duration.ofSeconds(5)));
    }

    private static RemoteMcpEndpoint endpoint(String protocol, String url, String apiKey) {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setId("id-1");
        endpoint.setName("db-sandbox");
        endpoint.setEndpoint(url);
        endpoint.setProtocol(protocol);
        endpoint.setHeaders("{\"X-Trace\":\"v\"}");
        endpoint.setApiKey(apiKey);
        endpoint.setTimeout(30);
        return endpoint;
    }
}
