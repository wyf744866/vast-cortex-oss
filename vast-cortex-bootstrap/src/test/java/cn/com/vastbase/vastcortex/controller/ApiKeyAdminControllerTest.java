package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.service.ApiKeyAdminAppService;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import cn.com.vastbase.vastcortex.support.PublicApiBaseResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ApiKeyAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class,
        PublicApiBaseResolver.class
})
@TestPropertySource(properties = "server.port=18085")
class ApiKeyAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String BASE = "/api/v1/admin/api-keys";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @MockitoBean
    private ApiKeyAdminAppService apiKeyAdminAppService;

    @MockitoBean
    private cn.com.vastbase.vastcortex.service.ProjectResourceMatrixService projectResourceMatrixService;

    @MockitoBean
    private JwtService jwtService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
    }

    @Test
    void listRequiresJwt() throws Exception {
        mockMvc.perform(get(BASE))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listReturnsItemsWithoutPlainKey() throws Exception {
        when(apiKeyService.list()).thenReturn(List.of(
                new ApiKeyRecord("id1", "demo-app", "vc_abcd1234", Instant.parse("2026-01-01T00:00:00Z"))));

        mockMvc.perform(get(BASE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("id1"))
                .andExpect(jsonPath("$[0].name").value("demo-app"))
                .andExpect(jsonPath("$[0].keyPrefix").value("vc_abcd1234"))
                .andExpect(jsonPath("$[0].plainKey").doesNotExist());
    }

    @Test
    void createReturnsPlainKeyOnce() throws Exception {
        when(apiKeyService.create("demo-app")).thenReturn(
                new ApiKeyService.CreatedApiKey("id1", "demo-app", "vc_abcd1234", "vc_abcd1234secrethex"));

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"demo-app"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.plainKey").value("vc_abcd1234secrethex"))
                .andExpect(jsonPath("$.keyPrefix").value("vc_abcd1234"));
    }

    @Test
    void createRejectsNameLongerThan128() throws Exception {
        String tooLong = "n".repeat(129);
        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
    }

    @Test
    void getReturnsPlainKey() throws Exception {
        when(apiKeyService.get("id1")).thenReturn(
                new ApiKeyService.CreatedApiKey("id1", "demo-app", "vc_abcd1234", "vc_abcd1234secrethex"));

        mockMvc.perform(get(BASE + "/id1").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("id1"))
                .andExpect(jsonPath("$.plainKey").value("vc_abcd1234secrethex"))
                .andExpect(jsonPath("$.apiBaseUrl").value("http://localhost:18085/api/v1"));
    }

    @Test
    void deleteDelegatesToAppService() throws Exception {
        when(apiKeyAdminAppService.requireDeletable("id1")).thenReturn(
                new ApiKeyService.CreatedApiKey("id1", "demo-app", "vc_abcd", "vc_abcdsecret"));

        mockMvc.perform(delete(BASE + "/id1").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isNoContent());
        verify(apiKeyAdminAppService).requireDeletable(eq("id1"));
        verify(apiKeyAdminAppService).delete(eq("id1"));
    }

    @Test
    void deleteRejectedWhenAppServiceRejects() throws Exception {
        doThrow(new VastCortexBadRequestException("api key project is bound to evaluation; unbind first"))
                .when(apiKeyAdminAppService).requireDeletable("id1");

        mockMvc.perform(delete(BASE + "/id1").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
        verify(apiKeyAdminAppService, org.mockito.Mockito.never()).delete(eq("id1"));
    }
}
