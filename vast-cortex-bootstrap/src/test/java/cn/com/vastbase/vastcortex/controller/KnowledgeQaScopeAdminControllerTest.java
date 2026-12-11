package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScope;
import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScopeService;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = KnowledgeQaScopeAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class KnowledgeQaScopeAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String API_KEY = AuthTestFixtures.VALID_API_KEY;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KnowledgeQaScopeService knowledgeQaScopeService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
        AuthTestFixtures.stubApiKey(apiKeyService);
    }

    @Test
    void getScopeRequiresJwt() throws Exception {
        mockMvc.perform(get("/api/v1/admin/knowledge-qa/scope")).andExpect(status().isUnauthorized());
    }

    @Test
    void getScopeRejectsApiKey() throws Exception {
        mockMvc.perform(get("/api/v1/admin/knowledge-qa/scope")
                        .header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getScopeOkWithJwt() throws Exception {
        KnowledgeQaScope scope = new KnowledgeQaScope(true, List.of("manual"));
        KnowledgeQaScopeService.KnowledgeQaScopeView view =
                new KnowledgeQaScopeService.KnowledgeQaScopeView(scope, true, List.of("manual"));
        when(knowledgeQaScopeService.get()).thenReturn(view);

        mockMvc.perform(get("/api/v1/admin/knowledge-qa/scope")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoManaged").value(true))
                .andExpect(jsonPath("$.corpora[0]").value("manual"))
                .andExpect(jsonPath("$.defaulted").value(true))
                .andExpect(jsonPath("$.effectiveCorpora[0]").value("manual"));
    }

    @Test
    void putScopeRejectsApiKey() throws Exception {
        mockMvc.perform(put("/api/v1/admin/knowledge-qa/scope")
                        .header("Authorization", "Bearer " + API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoManaged\":false,\"corpora\":[\"manual\"]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void putScopeValidatesCorpora() throws Exception {
        when(knowledgeQaScopeService.save(any(KnowledgeQaScope.class)))
                .thenThrow(new VastCortexBadRequestException("unknown corpus: ghost"));

        mockMvc.perform(put("/api/v1/admin/knowledge-qa/scope")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoManaged\":false,\"corpora\":[\"ghost\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void putScopeOkWithJwt() throws Exception {
        KnowledgeQaScope saved = new KnowledgeQaScope(false, List.of("manual"));
        KnowledgeQaScopeService.KnowledgeQaScopeView view =
                new KnowledgeQaScopeService.KnowledgeQaScopeView(saved, false, List.of("manual"));
        when(knowledgeQaScopeService.save(any(KnowledgeQaScope.class))).thenReturn(view);

        mockMvc.perform(put("/api/v1/admin/knowledge-qa/scope")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoManaged\":false,\"corpora\":[\"manual\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoManaged").value(false))
                .andExpect(jsonPath("$.defaulted").value(false));
    }
}