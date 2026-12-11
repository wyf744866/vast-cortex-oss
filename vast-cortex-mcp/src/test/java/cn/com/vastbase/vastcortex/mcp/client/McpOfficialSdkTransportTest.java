package cn.com.vastbase.vastcortex.mcp.client;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.probe.McpProbeClient;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 探活和 tools/call 都走官方 SDK：http 只能是 Streamable HTTP，sse 只能是 SSE。
 */
class McpOfficialSdkTransportTest {

    private SdkBackedMcpFixture fixture;
    private McpClient mcpClient;
    private McpProbeClient probeClient;

    @BeforeEach
    void setUp() throws Exception {
        fixture = SdkBackedMcpFixture.start();
        mcpClient = new McpClient();
        probeClient = new McpProbeClient(mcpClient);
    }

    @AfterEach
    void tearDown() {
        if (mcpClient != null) {
            mcpClient.destroy();
        }
        if (fixture != null) {
            fixture.close();
        }
    }

    @Test
    void handRolledJsonRpcEntryPointsAreGone() throws Exception {
        assertThrows(NoSuchMethodException.class,
                () -> McpClient.class.getMethod("extractJsonPayload", String.class, Object.class));
        for (Class<?> nested : McpClient.class.getDeclaredClasses()) {
            assertFalse("McpDialectException".equals(nested.getSimpleName()));
            assertFalse("McpClientHttpException".equals(nested.getSimpleName()));
        }
        Path classFile = Path.of("target/classes/cn/com/vastbase/vastcortex/mcp/client/McpClient.class");
        String utf = Files.readString(classFile, StandardCharsets.ISO_8859_1);
        assertTrue(utf.contains("io/modelcontextprotocol/client/McpSyncClient"), utf);
        assertFalse(utf.contains("extractJsonPayload"));
    }

    @Test
    void httpProbeAndCallShareStreamableSdkTransport() throws Exception {
        fixture.setMode(SdkBackedMcpFixture.MODE_SUCCESS);
        RemoteMcpEndpoint endpoint = httpEndpoint(null);

        ProbeAttempt probe = probeClient.probe(endpoint);
        McpToolCallResult call = mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "select 1"));

        assertEquals(ProbeStatus.OK, probe.getStatus(), probe.getMessage());
        assertTrue(probe.getSummaryJson().contains("execute_sql"));
        assertTrue(call.isOk());
        assertTrue(call.getTextContent().contains("\"status\":\"success\""));
        assertTrue(fixture.protocolHeaders().size() >= 2, fixture.protocolHeaders().toString());
        assertEquals("POST", firstMethodFor("/mcp"));
        assertFalse(pathsContain("/sse"), fixture.requests().toString());
    }

    @Test
    void httpDoesNotFallBackToSseWhenStreamableFailsClosed() throws Exception {
        fixture.setMode(SdkBackedMcpFixture.MODE_HTTP_401);
        RemoteMcpEndpoint endpoint = httpEndpoint("ep-auth");

        ProbeAttempt probe = probeClient.probe(endpoint);

        assertEquals(ProbeStatus.AUTH_FAILED, probe.getStatus(), probe.getMessage());
        assertEquals("POST", firstMethodFor("/mcp"));
        assertFalse(pathsContain("/sse"), fixture.requests().toString());
    }

    @Test
    void sseProbeAndCallUseSseTransportOnly() throws Exception {
        fixture.setMode(SdkBackedMcpFixture.MODE_SUCCESS);
        RemoteMcpEndpoint endpoint = sseEndpoint("ep-sse");

        ProbeAttempt probe = probeClient.probe(endpoint);
        McpToolCallResult call = mcpClient.callTool(endpoint, "execute_sql", Map.of("query", "select 1"));

        assertEquals(ProbeStatus.OK, probe.getStatus(), probe.getMessage());
        assertTrue(call.isOk(), call.getErrorMessage());
        assertEquals("GET", firstMethodFor("/sse"));
        assertTrue(pathsContain("/message"), fixture.requests().toString());
        assertFalse(postedStreamableToSseUrl(), fixture.requests().toString());
    }

    @Test
    void emptyToolsListIsSuccessfulProbe() {
        fixture.setMode(SdkBackedMcpFixture.MODE_EMPTY_TOOLS);
        ProbeAttempt probe = probeClient.probe(httpEndpoint(null));

        assertEquals(ProbeStatus.OK, probe.getStatus(), probe.getMessage());
        assertTrue(probe.getSummaryJson().contains("\"total\":0"));
    }

    @Test
    void callToolMapsToolErrorHttpAndJsonRpc() {
        RemoteMcpEndpoint endpoint = httpEndpoint(null);

        fixture.setMode(SdkBackedMcpFixture.MODE_TOOL_ERROR);
        McpToolCallResult toolError = mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "bad"));
        assertTrue(toolError.isToolIsError());
        assertTrue(toolError.getTextContent().contains("Vastbase execute failed"));

        fixture.setMode(SdkBackedMcpFixture.MODE_HTTP_503);
        McpToolCallResult http = mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "x"));
        assertTrue(http.isHttpError(), http.getErrorMessage());
        assertEquals(503, http.getHttpStatus());

        fixture.setMode(SdkBackedMcpFixture.MODE_JSON_RPC_ERROR);
        McpToolCallResult rpc = mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "x"));
        assertTrue(rpc.isJsonRpcError(), rpc.getErrorMessage());
        assertTrue(rpc.getErrorMessage().contains("json-rpc error"));
        assertTrue(rpc.getErrorMessage().contains("boom"));
    }

    @Test
    void callToolCachesInitializedClientUntilFingerprintChanges() {
        fixture.setMode(SdkBackedMcpFixture.MODE_SUCCESS);
        RemoteMcpEndpoint endpoint = httpEndpoint("ep-cache");
        endpoint.setApiKey("k1");

        assertTrue(mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "1")).isOk());
        assertTrue(mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "2")).isOk());
        assertEquals(1, fixture.initializeCount());

        ProbeAttempt probe = probeClient.probe(endpoint);
        assertEquals(ProbeStatus.OK, probe.getStatus(), probe.getMessage());
        assertEquals(2, fixture.initializeCount(), "探活必须新建 client，不能复用 tools/call 缓存");

        assertTrue(mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "3")).isOk());
        assertEquals(2, fixture.initializeCount(), "探活关掉的 client 不应拆掉 tools/call 缓存");

        endpoint.setApiKey("k2");
        assertTrue(mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "4")).isOk());
        assertEquals(3, fixture.initializeCount(), "apiKey 变化必须关掉旧 client 再 initialize");
        assertTrue(fixture.authorizations().contains("Bearer k2"), fixture.authorizations().toString());
    }

    @Test
    void headersAndApiKeyAreSentOnOfficialClient() {
        fixture.setMode(SdkBackedMcpFixture.MODE_SUCCESS);
        RemoteMcpEndpoint endpoint = httpEndpoint("ep-headers");
        endpoint.setApiKey("secret-key");
        endpoint.setHeaders("{\"X-Tenant\":\"acme\"}");

        assertTrue(mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "1")).isOk());

        assertTrue(fixture.authorizations().contains("Bearer secret-key"), fixture.authorizations().toString());
        assertTrue(fixture.tenantHeaders().contains("acme"), fixture.tenantHeaders().toString());
    }

    @Test
    void callToolRebuildsClientAfterSessionNotFound() {
        fixture.setMode(SdkBackedMcpFixture.MODE_SESSION_404_THEN_OK);
        RemoteMcpEndpoint endpoint = httpEndpoint("ep-retry");

        McpToolCallResult result = mcpClient.callTool(endpoint, "execute_sql", Map.of("sql", "1"));

        assertTrue(result.isOk(), result.getErrorMessage());
        // SDK 0.17.2 自己会因 session 404 再 initialize 一次，门面再关旧 client 重建，所以次数不少于 2。
        assertTrue(fixture.initializeCount() >= 2,
                "initializeCount=" + fixture.initializeCount());
    }

    @Test
    void stdioIsRejectedWithoutSwitchingTransport() {
        RemoteMcpEndpoint endpoint = httpEndpoint(null);
        endpoint.setProtocol(McpDefaults.PROTOCOL_STDIO);

        McpToolCallResult call = mcpClient.callTool(endpoint, "execute_sql", Map.of());
        ProbeAttempt probe = probeClient.probe(endpoint);

        assertTrue(call.isJsonRpcError(), call.getErrorMessage());
        assertTrue(call.getErrorMessage().contains("http or sse"));
        assertEquals(ProbeStatus.UNVERIFIED, probe.getStatus());
        assertTrue(fixture.requests().isEmpty(), fixture.requests().toString());
    }

    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS)
    void silentSseProbeTimesOutInsteadOfHanging() {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setEndpoint(fixture.baseUrl() + "/silent-sse");
        endpoint.setProtocol(McpDefaults.PROTOCOL_SSE);

        long started = System.nanoTime();
        ProbeAttempt attempt = probeClient.probe(endpoint);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        assertEquals(ProbeStatus.UNREACHABLE, attempt.getStatus(), attempt.getMessage());
        assertTrue(elapsedMs < ProbeTimeouts.PROBE_READ_TIMEOUT.toMillis() + 5_000L,
                "elapsedMs=" + elapsedMs + " message=" + attempt.getMessage());
    }

    private RemoteMcpEndpoint httpEndpoint(String id) {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setId(id);
        endpoint.setEndpoint(fixture.baseUrl() + "/mcp");
        endpoint.setProtocol(McpDefaults.PROTOCOL_HTTP);
        endpoint.setTimeout(5);
        return endpoint;
    }

    private RemoteMcpEndpoint sseEndpoint(String id) {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setId(id);
        endpoint.setEndpoint(fixture.baseUrl() + "/sse");
        endpoint.setProtocol(McpDefaults.PROTOCOL_SSE);
        endpoint.setTimeout(5);
        return endpoint;
    }

    private String firstMethodFor(String path) {
        for (String request : fixture.requests()) {
            if (request.endsWith(" " + path) || request.endsWith(path)) {
                int space = request.indexOf(' ');
                return space < 0 ? request : request.substring(0, space);
            }
        }
        return "";
    }

    private boolean pathsContain(String path) {
        for (String request : fixture.requests()) {
            if (request.endsWith(" " + path)) {
                return true;
            }
        }
        return false;
    }

    private boolean postedStreamableToSseUrl() {
        for (String request : fixture.requests()) {
            if (request.equals("POST /sse")) {
                return true;
            }
        }
        return false;
    }
}
