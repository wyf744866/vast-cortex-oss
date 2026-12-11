package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = EvaluationAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class EvaluationAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String BASE = "/api/v1/admin/evaluation";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EvaluationService evaluationService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
    }

    @Test
    void listIncludesProjectsAndMasksSecret() throws Exception {
        EvaluationConnection row = sample("id1", true);
        row.setSecretKey("sk-secret");
        row.setProjects(List.of("xiaohailing"));
        when(evaluationService.list()).thenReturn(List.of(row));

        mockMvc.perform(get(BASE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("id1"))
                .andExpect(jsonPath("$[0].projects[0]").value("xiaohailing"))
                .andExpect(jsonPath("$[0].secretKey").value("****"));
    }

    @Test
    void createPassesProjects() throws Exception {
        EvaluationConnection saved = sample("new-id", true);
        saved.setProjects(List.of("xiaohailing"));
        when(evaluationService.create(any())).thenReturn(saved);

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"lf-1",
                                  "type":"langfuse",
                                  "baseUrl":"https://langfuse.example",
                                  "publicKey":"pk",
                                  "secretKey":"sk",
                                  "enabled":true,
                                  "projects":["xiaohailing"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.projects[0]").value("xiaohailing"));

        ArgumentCaptor<EvaluationConnection> captor = ArgumentCaptor.forClass(EvaluationConnection.class);
        verify(evaluationService).create(captor.capture());
        assertThat(captor.getValue().getProjects()).containsExactly("xiaohailing");
    }

    @Test
    void createUnknownProjectReturnsBadRequest() throws Exception {
        when(evaluationService.create(any())).thenThrow(
                new VastCortexBadRequestException("unknown api key project name: missing"));

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"lf-1",
                                  "type":"langfuse",
                                  "baseUrl":"https://langfuse.example",
                                  "publicKey":"pk",
                                  "secretKey":"sk",
                                  "projects":["missing"]
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createDuplicateEnabledBindingReturnsBadRequest() throws Exception {
        doThrow(new VastCortexBadRequestException(
                "project already bound to another enabled evaluation: xiaohailing"))
                .when(evaluationService).create(any());

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name":"lf-2",
                                  "type":"langfuse",
                                  "baseUrl":"https://langfuse.example",
                                  "publicKey":"pk",
                                  "secretKey":"sk",
                                  "projects":["xiaohailing"]
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    private static EvaluationConnection sample(String id, boolean enabled) {
        EvaluationConnection row = new EvaluationConnection();
        row.setId(id);
        row.setName("lf-1");
        row.setType(EvaluationConnection.TYPE_LANGFUSE);
        row.setBaseUrl("https://langfuse.example");
        row.setPublicKey("pk");
        row.setEnabled(enabled);
        return row;
    }
}
