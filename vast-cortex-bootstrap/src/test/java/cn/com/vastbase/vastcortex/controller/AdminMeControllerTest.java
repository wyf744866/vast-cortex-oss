package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.model.AdminMeProfile;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.AuthService;
import cn.com.vastbase.vastcortex.auth.service.JwtPrincipal;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.auth.service.LoginAttemptGuard;
import cn.com.vastbase.vastcortex.auth.support.AdminPasswordRules;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminMeController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class AdminMeControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String ME = "/api/v1/admin/me";
    private static final String PASSWORD = "/api/v1/admin/me/password";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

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
    void changePasswordWithoutJwtIs401() throws Exception {
        mockMvc.perform(post(PASSWORD)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"oldPassword":"admin123","newPassword":"newpass12"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
        verify(authService, never()).changePassword(eq("admin"), eq("admin123"), eq("newpass12"));
    }

    @Test
    void meWithoutJwtIs401() throws Exception {
        mockMvc.perform(get(ME))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsPasswordChangeRecommended() throws Exception {
        when(authService.getProfile(org.mockito.ArgumentMatchers.any(AdminUser.class))).thenReturn(
                new AdminMeProfile("admin", "admin", "admin", "superadmin", true));

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("admin"))
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.role").value("superadmin"))
                .andExpect(jsonPath("$.passwordChangeRecommended").value(true));
        verify(authService).getProfile(org.mockito.ArgumentMatchers.any(AdminUser.class));
    }

    @Test
    void meUsesRequestAttributeUserWithoutUsernameLookup() throws Exception {
        AdminUser user = AuthTestFixtures.seededSuperadmin();
        when(jwtService.requirePrincipal(TOKEN)).thenReturn(AuthTestFixtures.principalFor(user));
        when(authService.getProfile(user)).thenReturn(
                new AdminMeProfile("admin", "admin", "admin", "superadmin", true));

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.passwordChangeRecommended").value(true));

        verify(authService).getProfile(user);
        verify(authService, never()).getProfile(anyString());
    }

    @Test
    void wrongOldPasswordIs400() throws Exception {
        doThrow(new VastCortexBadRequestException(AdminPasswordRules.MESSAGE_OLD_INCORRECT))
                .when(authService).changePassword("admin", "wrong-old", "newpass12");

        mockMvc.perform(post(PASSWORD)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"oldPassword":"wrong-old","newPassword":"newpass12"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"))
                .andExpect(jsonPath("$.message").value(AdminPasswordRules.MESSAGE_OLD_INCORRECT));
    }

    @Test
    void changePasswordSuccessSignalsRelogin() throws Exception {
        mockMvc.perform(post(PASSWORD)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"oldPassword":"admin123","newPassword":"newpass12"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reloginRequired").value(true));
        verify(authService).changePassword("admin", "admin123", "newpass12");
    }

    @Test
    void newPasswordShorterThanMinUtf8BytesIs400WithoutCallingService() throws Exception {
        String tooShort = "a".repeat(AdminPasswordRules.MIN_UTF8_BYTES - 1);
        String body = "{\"oldPassword\":\"admin123\",\"newPassword\":\"" + tooShort + "\"}";

        mockMvc.perform(post(PASSWORD)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"))
                .andExpect(jsonPath("$.message").value("newPassword " + AdminPasswordRules.MESSAGE_LENGTH_INVALID));
        verify(authService, never()).changePassword(anyString(), anyString(), anyString());
    }

    @Test
    void minUtf8BytePasswordReachesService() throws Exception {
        String min = "a".repeat(AdminPasswordRules.MIN_UTF8_BYTES);
        String body = "{\"oldPassword\":\"admin123\",\"newPassword\":\"" + min + "\"}";

        mockMvc.perform(post(PASSWORD)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
        verify(authService).changePassword("admin", "admin123", min);
    }

    @Test
    void multiByteNewPasswordOverUtf8MaxIs400WithoutCallingService() throws Exception {
        String tooLong = "测".repeat(25);
        String body = "{\"oldPassword\":\"admin123\",\"newPassword\":\"" + tooLong + "\"}";

        mockMvc.perform(post(PASSWORD)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"))
                .andExpect(jsonPath("$.message").value("newPassword " + AdminPasswordRules.MESSAGE_LENGTH_INVALID));
        verify(authService, never()).changePassword(anyString(), anyString(), anyString());
    }

    @Test
    void maxUtf8ByteCjkPasswordReachesService() throws Exception {
        String max = "测".repeat(24);
        String body = "{\"oldPassword\":\"admin123\",\"newPassword\":\"" + max + "\"}";

        mockMvc.perform(post(PASSWORD)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
        verify(authService).changePassword("admin", "admin123", max);
    }
}
