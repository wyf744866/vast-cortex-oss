package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.auth.service.AdminUserAdminService;
import cn.com.vastbase.vastcortex.auth.service.AdminUserAdminService.PageResult;
import cn.com.vastbase.vastcortex.auth.service.AdminUserAdminService.UserSummary;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.auth.service.LoginAttemptGuard;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminUserAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class AdminUserAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String USERS = "/api/v1/admin/users";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminUserAdminService adminUserAdminService;

    @MockitoBean
    private LoginAttemptGuard loginAttemptGuard;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
    }

    @Test
    void userRoleForbiddenOnUsersList() throws Exception {
        AdminUser plain = AuthTestFixtures.seededSuperadmin();
        plain.setId("alice");
        plain.setUsername("alice");
        plain.setRole(UserRole.USER.getCode());
        plain.setStatus(UserStatus.ACTIVE.getCode());
        AuthTestFixtures.stubJwt(jwtService, plain);

        mockMvc.perform(get(USERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("forbidden"));
    }

    @Test
    void adminCanListUsers() throws Exception {
        AdminUser admin = AuthTestFixtures.seededSuperadmin();
        admin.setId("bob");
        admin.setUsername("bob");
        admin.setRole(UserRole.ADMIN.getCode());
        AuthTestFixtures.stubJwt(jwtService, admin);

        when(adminUserAdminService.list(any(), anyInt(), anyInt())).thenReturn(
                new PageResult(List.of(
                        new UserSummary("alice", "alice", "Alice", "user", "active", "default", "默认", null)),
                        1L));

        mockMvc.perform(get(USERS).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].username").value("alice"));
    }
}
