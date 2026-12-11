package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDataset;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetPage;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteHit;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeRetrieveService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = RemoteKnowledgeAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class RemoteKnowledgeAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String API_KEY = AuthTestFixtures.VALID_API_KEY;
    private static final String ID = "kb-1";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RemoteKnowledgeService remoteKnowledgeService;

    @MockitoBean
    private RemoteKnowledgeRetrieveService retrieveService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stub() {
        AuthTestFixtures.stubJwt(jwtService);
        AuthTestFixtures.stubApiKey(apiKeyService);
    }

    @Test
    void datasetsRequireJwt() throws Exception {
        mockMvc.perform(get("/api/v1/admin/remote-knowledge/{id}/datasets", ID))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void datasetsRejectApiKey() throws Exception {
        mockMvc.perform(get("/api/v1/admin/remote-knowledge/{id}/datasets", ID)
                        .header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void datasetsOkWithJwt() throws Exception {
        RemoteDatasetPage page = new RemoteDatasetPage();
        RemoteDataset ds = new RemoteDataset();
        ds.setId("d1");
        ds.setName("demo");
        page.setItems(List.of(ds));
        page.setTotal(1);
        when(remoteKnowledgeService.listDatasets(eq(ID), any())).thenReturn(page);

        mockMvc.perform(get("/api/v1/admin/remote-knowledge/{id}/datasets", ID)
                        .header("Authorization", "Bearer " + TOKEN)
                        .param("page", "1")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("demo"));
    }

    @Test
    void datasetsDisabledReturnsBadRequest() throws Exception {
        when(remoteKnowledgeService.listDatasets(eq(ID), any()))
                .thenThrow(RemoteKnowledgeUnavailableException.disabled());

        mockMvc.perform(get("/api/v1/admin/remote-knowledge/{id}/datasets", ID)
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void datasetsUpstreamReturns502() throws Exception {
        when(remoteKnowledgeService.listDatasets(eq(ID), any()))
                .thenThrow(RemoteKnowledgeUnavailableException.upstream("unreachable"));

        mockMvc.perform(get("/api/v1/admin/remote-knowledge/{id}/datasets", ID)
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("unreachable"));
    }

    @Test
    void searchRejectsApiKey() throws Exception {
        mockMvc.perform(post("/api/v1/admin/remote-knowledge/{id}/search", ID)
                        .header("Authorization", "Bearer " + API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"datasetIds\":[\"d1\"]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void searchOkWithJwt() throws Exception {
        RemoteHit hit = new RemoteHit();
        hit.setContent("c");
        hit.setDocumentName("doc");
        hit.setDatasetId("d1");
        hit.setScore(0.8);
        when(retrieveService.retrieve(eq(ID), eq(List.of("d1")), eq("q"), any()))
                .thenReturn(List.of(hit));

        mockMvc.perform(post("/api/v1/admin/remote-knowledge/{id}/search", ID)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"datasetIds\":[\"d1\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.empty").value(false))
                .andExpect(jsonPath("$.hits[0].content").value("c"));
    }

    @Test
    void searchUpstreamReturns502() throws Exception {
        when(retrieveService.retrieve(eq(ID), any(), any(), any()))
                .thenThrow(RemoteKnowledgeUnavailableException.upstream("timeout"));

        mockMvc.perform(post("/api/v1/admin/remote-knowledge/{id}/search", ID)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"datasetIds\":[\"d1\"]}"))
                .andExpect(status().isBadGateway());
    }
}
