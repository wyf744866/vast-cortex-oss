package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.controller.AgentSessionController;
import cn.com.vastbase.vastcortex.controller.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 断言 Agent 路径仅接受控制台 JWT，业务 API Key 不可用。
 */
@WebMvcTest(controllers = AgentSessionController.class)
@EnableConfigurationProperties(AgentProperties.class)
@Import({
        GlobalExceptionHandler.class,
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        AgentAuthSupport.class
})
class AuthWebConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway chatGateway;

    @MockitoBean
    private cn.com.vastbase.vastcortex.agent.session.AgentSessionService agentSessionService;

    @MockitoBean
    private cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService historyService;

    @MockitoBean
    private cn.com.vastbase.vastcortex.support.agentsse.AguiSseEmitterBridge aguiSseEmitterBridge;

    @MockitoBean
    private cn.com.vastbase.vastcortex.llm.service.ModelConfigService modelConfigService;

    @MockitoBean
    private cn.com.vastbase.vastcortex.llm.service.LlmProviderService llmProviderService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() throws Exception {
        AuthTestFixtures.stubJwt(jwtService);
        AuthTestFixtures.stubApiKey(apiKeyService);
        when(chatGateway.isEnabled()).thenReturn(true);
    }

    @Test
    void agentPathAcceptsJwt() throws Exception {
        mockMvc.perform(post("/api/v1/agent/skills/calls")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .header("X-Session-Id", "s1"))
                .andExpect(status().isNotImplemented());
    }

    @Test
    void agentPathRejectsApiKey() throws Exception {
        mockMvc.perform(post("/api/v1/agent/skills/calls")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_API_KEY)
                        .header("X-User-Id", "u1")
                        .header("X-Session-Id", "s1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }
}
