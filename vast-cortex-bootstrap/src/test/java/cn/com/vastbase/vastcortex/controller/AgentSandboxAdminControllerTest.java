package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxImageStatus;
import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxStatus;
import cn.com.vastbase.vastcortex.agent.sandbox.service.AgentSandboxStatusService;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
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

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AgentSandboxAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class AgentSandboxAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String STATUS = "/api/v1/admin/agent/sandbox/status";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AgentSandboxStatusService statusService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
        AuthTestFixtures.stubApiKey(apiKeyService);
        when(statusService.current()).thenReturn(disabledStatus());
    }

    @Test
    void missingCredentialsRejected() throws Exception {
        mockMvc.perform(get(STATUS))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void businessApiKeyRejected() throws Exception {
        mockMvc.perform(get(STATUS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_API_KEY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void consoleJwtReadsStatusWithoutDocker() throws Exception {
        mockMvc.perform(get(STATUS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.dockerReachable").value(false))
                .andExpect(jsonPath("$.defaultImage").value("vastcortex-agent-sandbox:3.13"))
                .andExpect(jsonPath("$.defaultImageReady").value(false));
    }

    @Test
    void userRoleCanReadStatus() throws Exception {
        AdminUser user = new AdminUser("u1", "reader", "hash");
        user.setRole(UserRole.USER.getCode());
        user.setDepartmentId("default");
        user.setStatus(UserStatus.ACTIVE.getCode());
        user.setDisplayName("reader");
        AuthTestFixtures.stubJwt(jwtService, user);

        mockMvc.perform(get(STATUS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }

    private static AgentSandboxStatus disabledStatus() {
        return new AgentSandboxStatus(
                false,
                false,
                "DOCKER",
                false,
                "vastcortex-agent-sandbox:3.13",
                false,
                List.of(new AgentSandboxImageStatus("vastcortex-agent-sandbox:3.13", false)),
                "1g",
                1,
                256,
                "none",
                ".vast-cortex-workspace/sandbox");
    }
}
