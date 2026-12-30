package cn.com.vastbase.vastcortex.controller;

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
import cn.com.vastbase.vastcortex.platform.usage.dto.UsageQuery;
import cn.com.vastbase.vastcortex.platform.usage.service.UsageAuditQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UsageAuditAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class UsageAuditAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UsageAuditQueryService queryService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
        AuthTestFixtures.stubApiKey(apiKeyService);
        when(queryService.summary(any())).thenReturn(Map.of("agent", Map.of("total", 1)));
        when(queryService.listGatewayLogs(any())).thenReturn(Map.of(
                "items", List.of(), "total", 0, "page", 1, "pageSize", 20));
        when(queryService.listAgentRuns(any())).thenReturn(Map.of(
                "items", List.of(), "total", 0, "page", 1, "pageSize", 20));
    }

    @Test
    void missingCredentialRejected() throws Exception {
        mockMvc.perform(get("/api/v1/admin/usage/summary"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void businessApiKeyRejected() throws Exception {
        mockMvc.perform(get("/api/v1/admin/usage/agent-runs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_API_KEY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void adminJwtAccepted() throws Exception {
        mockMvc.perform(get("/api/v1/admin/usage/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk());
    }

    @Test
    void userCannotReadGatewayLogs() throws Exception {
        AuthTestFixtures.stubJwt(jwtService, user("u-a"));
        mockMvc.perform(get("/api/v1/admin/usage/gateway-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("forbidden"));
    }

    @Test
    void userAgentRunsIgnoresTamperedUserId() throws Exception {
        AuthTestFixtures.stubJwt(jwtService, user("u-a"));
        mockMvc.perform(get("/api/v1/admin/usage/agent-runs")
                        .param("userId", "u-b")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk());
        ArgumentCaptor<UsageQuery> captor = ArgumentCaptor.forClass(UsageQuery.class);
        verify(queryService).listAgentRuns(captor.capture());
        assertEquals("u-a", captor.getValue().getScopedUserId());
        assertEquals("u-a", captor.getValue().getUserId());
        assertFalse(captor.getValue().isAdminView());
    }

    @Test
    void userSummaryIsScoped() throws Exception {
        AuthTestFixtures.stubJwt(jwtService, user("u-a"));
        mockMvc.perform(get("/api/v1/admin/usage/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk());
        ArgumentCaptor<UsageQuery> captor = ArgumentCaptor.forClass(UsageQuery.class);
        verify(queryService).summary(captor.capture());
        assertEquals("u-a", captor.getValue().getScopedUserId());
        assertFalse(captor.getValue().isAdminView());
    }

    private static AdminUser user(String id) {
        AdminUser user = new AdminUser(id, "reader", "hash");
        user.setRole(UserRole.USER.getCode());
        user.setDepartmentId("default");
        user.setStatus(UserStatus.ACTIVE.getCode());
        user.setDisplayName("reader");
        return user;
    }
}
