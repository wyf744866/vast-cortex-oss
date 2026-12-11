package cn.com.vastbase.vastcortex.publicapi;

import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMessageRecord;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMetaRecord;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.controller.GlobalExceptionHandler;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PublicSessionHistoryController.class)
@Import({
        GlobalExceptionHandler.class,
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class
})
class PublicSessionHistoryControllerTest {

    private static final String TENANT = "key-test-key-id";
    private static final String USER = "alice";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AgentSessionHistoryService historyService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubApiKey(apiKeyService);
        AuthTestFixtures.stubJwt(jwtService);
        when(historyService.isHistoryEnabled()).thenReturn(true);
    }

    @Test
    void missingAuthIs401() throws Exception {
        mockMvc.perform(get("/api/v1/public/sessions").param("source", "agui"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listRejectsConsoleSource() throws Exception {
        mockMvc.perform(get("/api/v1/public/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_API_KEY)
                        .header("X-End-User-Id", USER)
                        .param("source", "console"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listSessionsBySource() throws Exception {
        when(historyService.listSessionsBySource(
                eq(TENANT), eq(USER), eq(AgentSessionSource.AGUI), anyInt()))
                .thenReturn(List.of(new AgentSessionMetaRecord(
                        "thread-1",
                        "你好",
                        "你好",
                        null,
                        "mdl-1",
                        "sql-helper",
                        null,
                        false,
                        1000L,
                        900L,
                        AgentSessionSource.AGUI)));

        mockMvc.perform(get("/api/v1/public/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_API_KEY)
                        .header("X-End-User-Id", USER)
                        .param("source", "agui")
                        .param("limit", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("agui"))
                .andExpect(jsonPath("$.items[0].id").value("thread-1"))
                .andExpect(jsonPath("$.items[0].agentId").value("sql-helper"))
                .andExpect(jsonPath("$.items[0].source").value("agui"));

        verify(historyService).listSessionsBySource(TENANT, USER, AgentSessionSource.AGUI, 20);
    }

    @Test
    void listMessagesNotFound() throws Exception {
        when(historyService.listMessagesBySource(
                anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(null);

        mockMvc.perform(get("/api/v1/public/sessions/missing/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_API_KEY)
                        .header("X-End-User-Id", USER)
                        .param("source", "agui"))
                .andExpect(status().isNotFound());
    }

    @Test
    void listMessagesOk() throws Exception {
        when(historyService.listMessagesBySource(
                eq(TENANT), eq(USER), eq("thread-1"), eq(AgentSessionSource.AGUI), anyInt()))
                .thenReturn(List.of(new AgentSessionMessageRecord(
                        7L,
                        "user",
                        "hi",
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        1100L)));

        mockMvc.perform(get("/api/v1/public/sessions/thread-1/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_API_KEY)
                        .header("X-End-User-Id", USER)
                        .param("source", "agui"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("agui"))
                .andExpect(jsonPath("$.items[0].id").value("7"))
                .andExpect(jsonPath("$.items[0].role").value("user"))
                .andExpect(jsonPath("$.items[0].content").value("hi"));
    }
}
