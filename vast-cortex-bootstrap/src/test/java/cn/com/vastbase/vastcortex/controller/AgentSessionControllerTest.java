package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.access.agui.PublicAguiEventAccumulator;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.session.AgentSessionService;
import cn.com.vastbase.vastcortex.agent.session.AgentSessionTurnOutcome;
import cn.com.vastbase.vastcortex.agent.session.AgentSessionTurnRequest;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMessageRecord;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthSupport;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.support.agentsse.AguiSseEmitterBridge;
import cn.com.vastbase.vastcortex.support.agentsse.AguiSseEmitterBridge.AguiSseBridgeRequest;
import io.agentscope.core.agui.event.AguiEvent;
import io.agentscope.core.agui.processor.AguiRequestProcessor;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AgentSessionController.class)
@EnableConfigurationProperties({AgentProperties.class, RagProperties.class})
@Import({
        GlobalExceptionHandler.class,
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        AgentAuthSupport.class
})
class AgentSessionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatGateway chatGateway;

    @MockitoBean
    private AgentSessionService agentSessionService;

    @MockitoBean
    private AgentSessionHistoryService historyService;

    @MockitoBean
    private AguiSseEmitterBridge aguiSseEmitterBridge;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @MockitoBean
    private cn.com.vastbase.vastcortex.llm.service.ModelConfigService modelConfigService;

    @MockitoBean
    private cn.com.vastbase.vastcortex.llm.service.LlmProviderService llmProviderService;

    @BeforeEach
    void stubAuth() throws Exception {
        AuthTestFixtures.stubApiKey(apiKeyService);
        AuthTestFixtures.stubJwt(jwtService);
    }

    @Test
    void missingAuthIs401() throws Exception {
        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header("X-Session-Id", "s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"hi\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void apiKeyIsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_API_KEY)
                        .header("X-User-Id", "u1")
                        .header("X-Session-Id", "s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"hi\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void jwtIgnoresMissingUserIdHeader() throws Exception {
        stubOpenTurnOk("s1");

        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"hi\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<AgentSessionTurnRequest> captor = ArgumentCaptor.forClass(AgentSessionTurnRequest.class);
        verify(agentSessionService).openTurn(captor.capture());
        assertEquals("hi", captor.getValue().message());
        assertEquals("s1", captor.getValue().sessionId());
        assertEquals("r1", captor.getValue().runId());
    }

    @Test
    void forwardsAgentIdToService() throws Exception {
        stubOpenTurnOk("s-orch");

        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s-orch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"hi\",\"agentId\":\"ops\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<AgentSessionTurnRequest> captor = ArgumentCaptor.forClass(AgentSessionTurnRequest.class);
        verify(agentSessionService).openTurn(captor.capture());
        assertEquals("ops", captor.getValue().agentId());
    }

    @Test
    void rejectsLegacyConfirmResultsWith400() throws Exception {
        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"runId":"r1","message":"hi","confirmResults":[
                                  {"id":"c1","name":"tool","confirmed":true}
                                ]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));

        verify(agentSessionService, never()).openTurn(any());
        verifyNoInteractions(aguiSseEmitterBridge);
    }

    @Test
    void serviceBadRequestReturnsHttp400() throws Exception {
        when(agentSessionService.openTurn(any()))
                .thenThrow(new VastCortexBadRequestException("modelId is not allowed when agent_id is set"));

        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s-agent")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"hi\",\"agentId\":\"ops\",\"modelId\":\"mdl_1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));

        verifyNoInteractions(aguiSseEmitterBridge);
    }

    @Test
    void notFoundBeforeStreamReturnsHttp404() throws Exception {
        when(agentSessionService.openTurn(any()))
                .thenThrow(new VastCortexNotFoundException("agent not found: test"));

        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"ping\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("not_found"));
    }

    @Test
    void serviceLlmUnavailableReturnsHttp503() throws Exception {
        when(agentSessionService.openTurn(any())).thenThrow(new VastCortexLLMUnavailableException());

        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"hi\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("llm_unavailable"));
    }

    @Test
    void skillCallReturns501WithSessionsHint() throws Exception {
        when(chatGateway.isEnabled()).thenReturn(true);
        mockMvc.perform(post("/api/v1/agent/skills/calls")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s1"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.error").value("not_implemented"))
                .andExpect(jsonPath("$.message").value(
                        "explicit skill invocation is not available; use POST /api/v1/agent/sessions"));
    }

    @Test
    void openTurnFailureDoesNotOpenSseStream() throws Exception {
        when(agentSessionService.openTurn(any())).thenThrow(new IllegalStateException("db down"));

        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"hi\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error").value("internal_error"));

        verifyNoInteractions(aguiSseEmitterBridge);
    }

    @Test
    void listSessionsDoesNotRequireSessionHeader() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(true);
        when(historyService.listSessions(anyString(), anyString(), anyInt())).thenReturn(java.util.List.of());

        mockMvc.perform(get("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.historyEnabled").value(true))
                .andExpect(jsonPath("$.items").isArray());
    }

    @Test
    void listSessionsWhenHistoryDisabledReturnsEmptyFlag() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(false);
        when(historyService.listSessions(anyString(), anyString(), anyInt())).thenReturn(java.util.List.of());

        mockMvc.perform(get("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.historyEnabled").value(false))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void getMessagesCrossUserIs404() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(true);
        when(historyService.listMessages(anyString(), anyString(), eq("other-session"), anyInt()))
                .thenReturn(null);

        mockMvc.perform(get("/api/v1/agent/sessions/other-session/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("not_found"));
    }

    @Test
    void getMessagesWhenHistoryDisabledIs503() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(false);

        mockMvc.perform(get("/api/v1/agent/sessions/s1/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("history_unavailable"));
    }

    @Test
    void getMessagesAskingExposesPendingConfirmsWithoutErrorFields() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(true);
        String payload = JsonUtils.toJson(List.of(Map.of(
                "id", "call_1",
                "interruptId", "intr-1",
                "name", "execute",
                "input", Map.of("command", "ls"))));
        when(historyService.listMessages(anyString(), anyString(), eq("s1"), anyInt()))
                .thenReturn(List.of(new AgentSessionMessageRecord(
                        9L,
                        "assistant",
                        "请确认",
                        null,
                        List.of(),
                        null,
                        "chat-1",
                        "asking",
                        AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE,
                        payload,
                        1200L)));

        mockMvc.perform(get("/api/v1/agent/sessions/s1/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].failed").value(false))
                .andExpect(jsonPath("$.items[0].awaitingToolConfirm").value(true))
                .andExpect(jsonPath("$.items[0].pendingToolConfirms[0].interruptId").value("intr-1"))
                .andExpect(jsonPath("$.items[0].pendingToolConfirms[0].name").value("execute"))
                .andExpect(jsonPath("$.items[0].errorCode").doesNotExist())
                .andExpect(jsonPath("$.items[0].errorMessage").doesNotExist());
    }

    @Test
    void getMessagesSupersededAskingDoesNotExposeAwaitingConfirm() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(true);
        String payload = JsonUtils.toJson(List.of(Map.of(
                "id", "call_1",
                "interruptId", "intr-1",
                "name", "execute_sql",
                "input", Map.of("sql", "SELECT 1"))));
        when(historyService.listMessages(anyString(), anyString(), eq("s1"), anyInt()))
                .thenReturn(List.of(
                        new AgentSessionMessageRecord(
                                1L,
                                "user",
                                "run",
                                null,
                                List.of(),
                                null,
                                null,
                                null,
                                null,
                                null,
                                1000L),
                        new AgentSessionMessageRecord(
                                2L,
                                "assistant",
                                "请确认",
                                null,
                                List.of(),
                                null,
                                "chat-1",
                                "asking",
                                AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE,
                                payload,
                                1100L),
                        new AgentSessionMessageRecord(
                                3L,
                                "assistant",
                                "已执行",
                                null,
                                List.of(),
                                null,
                                "chat-1",
                                "done",
                                null,
                                null,
                                1200L)));

        mockMvc.perform(get("/api/v1/agent/sessions/s1/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[1].awaitingToolConfirm").doesNotExist())
                .andExpect(jsonPath("$.items[1].pendingToolConfirms").doesNotExist())
                .andExpect(jsonPath("$.items[2].awaitingToolConfirm").doesNotExist());
    }

    @Test
    void patchEmptyBodyIs400() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(true);

        mockMvc.perform(patch("/api/v1/agent/sessions/s1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
    }

    @Test
    void patchBlankTitleIs400() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(true);
        when(historyService.existsSession(anyString(), anyString(), eq("s1"))).thenReturn(true);

        mockMvc.perform(patch("/api/v1/agent/sessions/s1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
    }

    @Test
    void patchPinnedLimitIs400WithReadableMessage() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(true);
        when(historyService.existsSession(anyString(), anyString(), eq("s1"))).thenReturn(true);
        doThrow(new AgentSessionHistoryService.PinnedLimitExceededException("limit"))
                .when(historyService).updatePinned(anyString(), anyString(), eq("s1"), eq(true));

        mockMvc.perform(patch("/api/v1/agent/sessions/s1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pinned\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"))
                .andExpect(jsonPath("$.message").value("置顶数量已达上限，请先取消部分置顶"));
    }

    @Test
    void deleteMissingSessionIs404() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(true);
        when(historyService.deleteSession(anyString(), anyString(), eq("s1"))).thenReturn(false);

        mockMvc.perform(delete("/api/v1/agent/sessions/s1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("not_found"));
    }

    @Test
    void deleteWhenHistoryDisabledIs503() throws Exception {
        when(historyService.isHistoryEnabled()).thenReturn(false);

        mockMvc.perform(delete("/api/v1/agent/sessions/s1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("history_unavailable"));
    }

    @Test
    void bridgesWithSameThreadIdForConsole() throws Exception {
        stubOpenTurnOk("s1");

        mockMvc.perform(post("/api/v1/agent/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":\"r1\",\"message\":\"hi\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<AguiSseBridgeRequest> captor = ArgumentCaptor.forClass(AguiSseBridgeRequest.class);
        verify(aguiSseEmitterBridge).bridge(captor.capture());
        assertEquals("s1", captor.getValue().clientThreadId());
        assertEquals("s1", captor.getValue().storeThreadId());
        assertTrue(captor.getValue().clientThreadId().equals(captor.getValue().storeThreadId()));
    }

    private void stubOpenTurnOk(String sessionId) {
        PublicAguiEventAccumulator accumulator = new PublicAguiEventAccumulator();
        AguiRequestProcessor.ProcessResult processResult = new AguiRequestProcessor.ProcessResult(
                mock(HarnessAgent.class),
                Flux.just(new AguiEvent.RunStarted(sessionId, "r1")),
                RuntimeContextStub.ctx(sessionId));
        AgentSessionTurnOutcome outcome = new AgentSessionTurnOutcome(
                Flux.just(new AguiEvent.RunStarted(sessionId, "r1")),
                sessionId,
                "default",
                "admin",
                null,
                null,
                accumulator,
                () -> {
                },
                processResult,
                false);
        when(agentSessionService.openTurn(any())).thenReturn(outcome);
        when(aguiSseEmitterBridge.bridge(any())).thenReturn(new SseEmitter());
    }

    /** 避免测试依赖完整 RuntimeContext 构造细节。 */
    private static final class RuntimeContextStub {
        static io.agentscope.core.agent.RuntimeContext ctx(String sessionId) {
            return io.agentscope.core.agent.RuntimeContext.builder()
                    .userId("admin")
                    .sessionId(sessionId)
                    .build();
        }
    }
}
