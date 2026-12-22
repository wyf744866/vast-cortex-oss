package cn.com.vastbase.vastcortex.publicapi;

import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.controller.GlobalExceptionHandler;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.publicapi.model.PublicRagCorpusSummary;
import cn.com.vastbase.vastcortex.rag.publicapi.service.PublicRagSearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 对外 RAG：走 {@link ApiKeyInterceptor} 的 MockMvc 验收。
 */
@WebMvcTest(controllers = PublicRagController.class)
@Import({
        GlobalExceptionHandler.class,
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class
})
class PublicRagControllerTest {

    private static final String KEY_A = AuthTestFixtures.VALID_API_KEY;
    private static final String KEY_B = "vc_test_api_key_other";
    private static final String SEARCH_BODY =
            "{\"corpus\":\"demo_kb\",\"query\":\"hello\",\"filters\":{\"source_db\":\"pg\"},\"topK\":3}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PublicRagController publicRagController;

    @MockitoBean
    private PublicRagSearchService publicRagSearchService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
        when(apiKeyService.requireValid(any())).thenAnswer(invocation -> {
            String presented = invocation.getArgument(0);
            if (KEY_A.equals(presented)) {
                return new ApiKeyRecord("test-key-id", AuthTestFixtures.VALID_API_KEY_PROJECT,
                        "vc_test_api", Instant.EPOCH);
            }
            if (KEY_B.equals(presented)) {
                return new ApiKeyRecord("other-key-id", "other-project", "vc_other", Instant.EPOCH);
            }
            throw new VastCortexException(VastCortexErrorCode.API_KEY_UNAUTHORIZED);
        });
        when(publicRagSearchService.listCorpora()).thenReturn(List.of(
                new PublicRagCorpusSummary(
                        "demo_kb", "演示库", "desc", List.of("source_db"), 8, true)));
        when(publicRagSearchService.search(eq("demo_kb"), eq("hello"), any(), eq(3)))
                .thenReturn(RagSearchResultView.fromHits(
                        List.of(new RetrievalHitItem("hello corpus", 0.91, RetrievalSource.VECTOR)),
                        true));
    }

    @Test
    void assemblySmokeRejectsMissingKey() throws Exception {
        mockMvc.perform(get("/api/v1/public/rag/corpora"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("api_key_unauthorized"));
        verify(publicRagSearchService, never()).listCorpora();
        assertTrueControllerWired();
    }

    @Test
    void missingKeyRejectedOnSearch() throws Exception {
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SEARCH_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("api_key_unauthorized"));
        verify(publicRagSearchService, never()).search(anyString(), anyString(), any(), anyInt());
    }

    @Test
    void invalidKeyRejected() throws Exception {
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer vc_invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SEARCH_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("api_key_unauthorized"));
        mockMvc.perform(get("/api/v1/public/rag/corpora")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer vc_invalid"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void consoleJwtRejected() throws Exception {
        mockMvc.perform(get("/api/v1/public/rag/corpora")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("api_key_unauthorized"));
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestFixtures.VALID_JWT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SEARCH_BODY))
                .andExpect(status().isUnauthorized());
        verify(publicRagSearchService, never()).listCorpora();
        verify(publicRagSearchService, never()).search(anyString(), anyString(), any(), anyInt());
    }

    @Test
    void validKeyListsEnabledManagedCorpora() throws Exception {
        mockMvc.perform(get("/api/v1/public/rag/corpora")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("demo_kb"))
                .andExpect(jsonPath("$[0].displayName").value("演示库"))
                .andExpect(jsonPath("$[0].description").value("desc"))
                .andExpect(jsonPath("$[0].filterKeys[0]").value("source_db"))
                .andExpect(jsonPath("$[0].topK").value(8))
                .andExpect(jsonPath("$[0].available").value(true))
                .andExpect(jsonPath("$[0].origin").doesNotExist());
    }

    @Test
    void anyValidKeySeesTheSameCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/public/rag/corpora")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("demo_kb"));
        mockMvc.perform(get("/api/v1/public/rag/corpora")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("demo_kb"));
    }

    @Test
    void emptyCatalogReturnsEmptyArray() throws Exception {
        when(publicRagSearchService.listCorpora()).thenReturn(List.of());
        mockMvc.perform(get("/api/v1/public/rag/corpora")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void searchEnabledManagedReturnsAlignedBody() throws Exception {
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SEARCH_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hitCount").value(1))
                .andExpect(jsonPath("$.source").value("VECTOR"))
                .andExpect(jsonPath("$.content").value("hello corpus"))
                .andExpect(jsonPath("$.hits[0].content").value("hello corpus"))
                .andExpect(jsonPath("$.hits[0].score").value(0.91))
                .andExpect(jsonPath("$.hits[0].source").value("VECTOR"))
                .andExpect(jsonPath("$.corpusAvailable").value(true));
    }

    @Test
    void unavailableIndexStillReturns200() throws Exception {
        when(publicRagSearchService.search(eq("demo_kb"), eq("hello"), any(), eq(3)))
                .thenReturn(RagSearchResultView.fromHits(List.of(), false));
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SEARCH_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.corpusAvailable").value(false))
                .andExpect(jsonPath("$.hitCount").value(0));
    }

    @Test
    void searchOutOfScopeReturnsUniform404() throws Exception {
        when(publicRagSearchService.search(eq("missing_kb"), anyString(), any(), anyInt()))
                .thenThrow(new VastCortexNotFoundException("corpus not found"));
        when(publicRagSearchService.search(eq("disabled_kb"), anyString(), any(), anyInt()))
                .thenThrow(new VastCortexNotFoundException("corpus not found"));
        when(publicRagSearchService.search(eq("rule"), anyString(), any(), anyInt()))
                .thenThrow(new VastCortexNotFoundException("corpus not found"));
        when(publicRagSearchService.search(eq("manual"), anyString(), any(), anyInt()))
                .thenThrow(new VastCortexNotFoundException("corpus not found"));

        assertSearchNotFound("missing_kb");
        assertSearchNotFound("disabled_kb");
        assertSearchNotFound("rule");
        assertSearchNotFound("manual");
    }

    @Test
    void illegalCorpusRejected() throws Exception {
        when(publicRagSearchService.search(eq("Demo-KB"), anyString(), any(), anyInt()))
                .thenThrow(new VastCortexBadRequestException("corpus key must match [a-z][a-z0-9_]*: Demo-KB"));
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"Demo-KB\",\"query\":\"hello\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
    }

    @Test
    void blankQueryRejected() throws Exception {
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"demo_kb\",\"query\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
        verify(publicRagSearchService, never()).search(anyString(), anyString(), any(), anyInt());
    }

    @Test
    void nullFilterValueRejected() throws Exception {
        when(publicRagSearchService.search(eq("demo_kb"), eq("hello"), any(), eq(3)))
                .thenThrow(new VastCortexBadRequestException("filter value is required: source_db"));
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"demo_kb\",\"query\":\"hello\","
                                + "\"filters\":{\"source_db\":null},\"topK\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"))
                .andExpect(jsonPath("$.message").value("filter value is required: source_db"));
        verify(publicRagSearchService).search(eq("demo_kb"), eq("hello"), any(), eq(3));
    }

    @Test
    void unknownFilterKeyRejected() throws Exception {
        when(publicRagSearchService.search(eq("demo_kb"), eq("hello"), any(), eq(3)))
                .thenThrow(new VastCortexBadRequestException("unknown filter key: other_key"));
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"demo_kb\",\"query\":\"hello\","
                                + "\"filters\":{\"other_key\":\"x\"},\"topK\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"))
                .andExpect(jsonPath("$.message").value("unknown filter key: other_key"));
    }

    @Test
    void negativeTopKRejected() throws Exception {
        when(publicRagSearchService.search(eq("demo_kb"), eq("hello"), any(), eq(-1)))
                .thenThrow(new VastCortexBadRequestException("topK must be between 0 and 50"));
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"demo_kb\",\"query\":\"hello\",\"topK\":-1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void topKAboveMaxRejected() throws Exception {
        when(publicRagSearchService.search(eq("demo_kb"), eq("hello"), any(), eq(51)))
                .thenThrow(new VastCortexBadRequestException("topK must be between 0 and 50"));
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"demo_kb\",\"query\":\"hello\",\"topK\":51}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void omittedTopKAndFiltersAreForwarded() throws Exception {
        when(publicRagSearchService.search(eq("demo_kb"), eq("hello"), any(), eq(0)))
                .thenReturn(RagSearchResultView.fromHits(List.of(), true));
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"demo_kb\",\"query\":\"hello\"}"))
                .andExpect(status().isOk());
        verify(publicRagSearchService).search(eq("demo_kb"), eq("hello"), any(), eq(0));
    }

    private void assertSearchNotFound(String corpus) throws Exception {
        mockMvc.perform(post("/api/v1/public/rag/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corpus\":\"" + corpus + "\",\"query\":\"hello\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("not_found"))
                .andExpect(jsonPath("$.message").value("corpus not found"));
    }

    private void assertTrueControllerWired() {
        if (publicRagController == null) {
            throw new AssertionError("PublicRagController was not injected");
        }
    }
}
