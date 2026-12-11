package cn.com.vastbase.vastcortex.mcp.client.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.mcp.client.McpToolCallResult;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpTransportException;
import io.modelcontextprotocol.spec.McpTransportSessionNotFoundException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.http.HttpTimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 钉住 SDK 异常到 {@link McpToolCallResult.Kind} / {@link ProbeStatus} 的对照表，避免语义漂移。
 */
class McpSdkExceptionTranslatorTest {

    @Test
    void jsonRpcErrorMapsToJsonRpcAndUnverified() {
        McpError error = McpError.builder(-32000).message("boom").build();

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.JSON_RPC_ERROR, call.getKind());
        assertTrue(call.getErrorMessage().contains("json-rpc error"));
        assertTrue(call.getErrorMessage().contains("code=-32000"));
        assertTrue(call.getErrorMessage().contains("boom"));
        assertFalse(call.isSessionMiss());
        assertEquals(ProbeStatus.UNVERIFIED, probe.getStatus());
        assertTrue(probe.getMessage().contains("boom"));
    }

    @Test
    void wrappedJsonRpcErrorStillMapsToJsonRpc() {
        RuntimeException wrapped = new RuntimeException(
                "Client failed to initialize",
                McpError.builder(-32602).message("Unsupported protocol version").build());

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(wrapped, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(wrapped, 0);

        assertEquals(McpToolCallResult.Kind.JSON_RPC_ERROR, call.getKind());
        assertTrue(call.getErrorMessage().contains("code=-32602"));
        assertTrue(call.getErrorMessage().contains("Unsupported protocol version"));
        assertEquals(ProbeStatus.UNVERIFIED, probe.getStatus());
    }

    @Test
    void jsonRpcSessionInvalidMessageMarksSessionMiss() {
        McpError error = McpError.builder(-32000).message("session expired for id xyz").build();

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.JSON_RPC_ERROR, call.getKind());
        assertTrue(call.isSessionMiss());
        assertEquals(ProbeStatus.UNVERIFIED, probe.getStatus());
    }

    @Test
    void streamableStatusCodeInMessageMapsToHttp() {
        McpTransportException error = new McpTransportException(
                "Server Not Found. Status code:404, response-event:ignored");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.HTTP_ERROR, call.getKind());
        assertEquals(404, call.getHttpStatus());
        assertTrue(call.getErrorMessage().contains("404"));
        assertFalse(call.isSessionMiss());
        assertEquals(ProbeStatus.UNREACHABLE, probe.getStatus());
    }

    @Test
    void sseNonOkMessageMapsAuthToAuthFailed() {
        RuntimeException error = new RuntimeException(
                "Sending message failed with a non-OK HTTP code: 401 - denied");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.HTTP_ERROR, call.getKind());
        assertEquals(401, call.getHttpStatus());
        assertEquals(ProbeStatus.AUTH_FAILED, probe.getStatus());
    }

    @Test
    void observedHttpStatusFillsStreamableFailureThatOmitsCode() {
        RuntimeException error = new RuntimeException("Failed to send message: AggregateResponseEvent[...]");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 503);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 503);

        assertEquals(McpToolCallResult.Kind.HTTP_ERROR, call.getKind());
        assertEquals(503, call.getHttpStatus());
        assertTrue(call.getErrorMessage().contains("503"));
        assertEquals(ProbeStatus.UNREACHABLE, probe.getStatus());
    }

    @Test
    void observedForbiddenMapsToAuthFailed() {
        RuntimeException error = new RuntimeException("Failed to send message: no status in text");

        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 403);
        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 403);

        assertEquals(ProbeStatus.AUTH_FAILED, probe.getStatus());
        assertEquals(McpToolCallResult.Kind.HTTP_ERROR, call.getKind());
        assertEquals(403, call.getHttpStatus());
    }

    @Test
    void sessionNotFoundDefaultsToHttp404WhenNoObservedStatus() {
        McpTransportSessionNotFoundException error = new McpTransportSessionNotFoundException("sess-1");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.HTTP_ERROR, call.getKind());
        assertEquals(McpSdkExceptionTranslator.SESSION_NOT_FOUND_HTTP_STATUS, call.getHttpStatus());
        assertTrue(call.isSessionMiss());
        assertEquals(ProbeStatus.UNREACHABLE, probe.getStatus());
    }

    @Test
    void sessionNotFoundPreservesObservedStatus() {
        McpTransportSessionNotFoundException error = new McpTransportSessionNotFoundException("sess-1");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 400);

        assertEquals(McpToolCallResult.Kind.HTTP_ERROR, call.getKind());
        assertEquals(400, call.getHttpStatus());
        assertTrue(call.isSessionMiss());
        assertTrue(call.getErrorMessage().contains("400"));
    }

    @Test
    void timeoutMapsToTransportAndUnreachable() {
        HttpTimeoutException error = new HttpTimeoutException("request timed out");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.TRANSPORT_ERROR, call.getKind());
        assertEquals("timeout", call.getErrorMessage());
        assertEquals(ProbeStatus.UNREACHABLE, probe.getStatus());
        assertEquals("timeout", probe.getMessage());
    }

    @Test
    void ioFailureMapsToTransport() {
        IOException error = new IOException("connection reset");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.TRANSPORT_ERROR, call.getKind());
        assertTrue(call.getErrorMessage().contains("connection reset"));
        assertEquals(ProbeStatus.UNREACHABLE, probe.getStatus());
    }

    @Test
    void invalidEndpointUrlMapsToTransportAndUnverified() {
        IllegalArgumentException error = new IllegalArgumentException("invalid endpoint url");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.TRANSPORT_ERROR, call.getKind());
        assertEquals("invalid endpoint url", call.getErrorMessage());
        assertEquals(ProbeStatus.UNVERIFIED, probe.getStatus());
    }

    @Test
    void illegalHeaderMapsToUnverifiedNotUnreachable() {
        IllegalArgumentException error = new IllegalArgumentException("unexpected char in header");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.JSON_RPC_ERROR, call.getKind());
        assertTrue(call.getErrorMessage().contains("unexpected char"));
        assertEquals(ProbeStatus.UNVERIFIED, probe.getStatus());
    }

    @Test
    void rejectedProtocolMapsToJsonRpcAndUnverified() {
        VastCortexBadRequestException error = new VastCortexBadRequestException(
                "mcp transport must be http or sse");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.JSON_RPC_ERROR, call.getKind());
        assertTrue(call.getErrorMessage().contains("http or sse"));
        assertEquals(ProbeStatus.UNVERIFIED, probe.getStatus());
    }

    @Test
    void jsonRpcParseFailureMapsToJsonRpc() {
        McpTransportException error = new McpTransportException("Error parsing JSON-RPC message: not json");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.JSON_RPC_ERROR, call.getKind());
        assertEquals(ProbeStatus.UNVERIFIED, probe.getStatus());
    }

    @Test
    void interruptedMapsToTransport() {
        InterruptedException error = new InterruptedException("stop");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.TRANSPORT_ERROR, call.getKind());
        assertEquals("interrupted", call.getErrorMessage());
        assertEquals(ProbeStatus.UNREACHABLE, probe.getStatus());
        assertEquals("interrupted", probe.getMessage());
    }

    @Test
    void genericTransportFailureStaysTransport() {
        RuntimeException error = new RuntimeException("socket closed");

        McpToolCallResult call = McpSdkExceptionTranslator.toToolCallResult(error, 0);
        ProbeAttempt probe = McpSdkExceptionTranslator.toProbeAttempt(error, 0);

        assertEquals(McpToolCallResult.Kind.TRANSPORT_ERROR, call.getKind());
        assertTrue(call.getErrorMessage().contains("socket closed"));
        assertEquals(ProbeStatus.UNREACHABLE, probe.getStatus());
    }
}
