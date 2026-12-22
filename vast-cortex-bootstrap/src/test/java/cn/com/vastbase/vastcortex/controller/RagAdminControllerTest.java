package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import cn.com.vastbase.vastcortex.rag.admin.model.RagIndexStatusView;
import cn.com.vastbase.vastcortex.rag.admin.service.RagCorpusAdminService;
import cn.com.vastbase.vastcortex.rag.admin.service.RagIndexAdminService;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = RagAdminController.class)
@Import({AuthWebConfig.class, AdminJwtInterceptor.class, DualAuthInterceptor.class, ApiKeyInterceptor.class, GlobalExceptionHandler.class})
class RagAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RagIndexAdminService ragIndexAdminService;

    @MockitoBean
    private RagCorpusAdminService ragCorpusAdminService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubProperties() {
        AuthTestFixtures.stubJwt(jwtService);
        when(ragIndexAdminService.status()).thenReturn(new RagIndexStatusView(VectorIndexStatus.DEGRADED));
    }

    @Test
    void statusRequiresToken() throws Exception {
        mockMvc.perform(get("/api/v1/admin/rag"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void statusWithTokenReturnsD10AggregateOnly() throws Exception {
        mockMvc.perform(get("/api/v1/admin/rag")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEGRADED"))
                .andExpect(jsonPath("$.corpusHashSummary").doesNotExist())
                .andExpect(jsonPath("$.corpora").doesNotExist());
    }

    @Test
    void searchRejectsApiKey() throws Exception {
        AuthTestFixtures.stubApiKey(apiKeyService);
        mockMvc.perform(post("/api/v1/admin/rag/search")
                        .header("Authorization", "Bearer " + AuthTestFixtures.VALID_API_KEY)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"rule\",\"query\":\"hello\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void legacyRebuildEndpointRemoved() throws Exception {
        mockMvc.perform(post("/api/v1/admin/rag/rebuild")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isNotFound());
    }
}
