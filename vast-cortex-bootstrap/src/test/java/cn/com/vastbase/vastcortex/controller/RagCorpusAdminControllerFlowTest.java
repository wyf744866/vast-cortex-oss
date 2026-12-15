package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.RagCorpusCreateRequest;
import cn.com.vastbase.vastcortex.api.dto.RagSearchRequest;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusImportResult;
import cn.com.vastbase.vastcortex.rag.admin.model.RagCorpusDetailView;
import cn.com.vastbase.vastcortex.rag.admin.model.RagIndexStatusView;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import cn.com.vastbase.vastcortex.rag.admin.service.RagCorpusAdminService;
import cn.com.vastbase.vastcortex.rag.admin.service.RagIndexAdminService;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {RagCorpusAdminController.class, RagAdminController.class})
@Import({AuthWebConfig.class, AdminJwtInterceptor.class, DualAuthInterceptor.class, ApiKeyInterceptor.class, GlobalExceptionHandler.class})
class RagCorpusAdminControllerFlowTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String CORPUS_KEY = "demo_kb";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private RagCorpusAdminService ragCorpusAdminService;

    @MockitoBean
    private RagIndexAdminService ragIndexAdminService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
        when(ragIndexAdminService.status()).thenReturn(new RagIndexStatusView(VectorIndexStatus.READY));
    }

    @Test
    void managedCorpusHttpFlowCreateImportRebuildSearch() throws Exception {
        CorpusKey key = CorpusKey.of(CORPUS_KEY);
        RagCorpusDetailView detail = new RagCorpusDetailView(
                CORPUS_KEY,
                "演示库",
                "",
                CorpusOrigin.MANAGED,
                CORPUS_KEY,
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                5,
                true,
                false,
                0,
                null,
                "");
        RagCorpusDetailView afterImport = new RagCorpusDetailView(
                CORPUS_KEY,
                "演示库",
                "",
                CorpusOrigin.MANAGED,
                CORPUS_KEY,
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                5,
                true,
                false,
                1,
                null,
                "");

        when(ragCorpusAdminService.createManagedCorpus(
                eq(CORPUS_KEY),
                eq("演示库"),
                any(),
                any(),
                any(),
                eq(5),
                any())).thenReturn(detail);
        when(ragCorpusAdminService.importFile(eq(key), eq("demo.txt"), any(), any(Long.class)))
                .thenReturn(new CorpusImportResult(List.of("demo.txt"), List.of()));
        when(ragCorpusAdminService.getCorpus(key)).thenReturn(afterImport);
        when(ragCorpusAdminService.search(eq(key), eq("hello"), any(), eq(3)))
                .thenReturn(new RagSearchResultView(
                        1, RetrievalSource.VECTOR, "hello", true,
                        List.of(new cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem(
                                "hello", 0.9, RetrievalSource.VECTOR))));
        when(ragCorpusAdminService.listParserExtensions()).thenReturn(List.of("md", "txt"));

        RagCorpusCreateRequest createBody = new RagCorpusCreateRequest();
        createBody.setKey(CORPUS_KEY);
        createBody.setDisplayName("演示库");
        createBody.setTopK(5);

        mockMvc.perform(post("/api/v1/admin/rag/corpora")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createBody)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value(CORPUS_KEY));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "demo.txt",
                "text/plain",
                "hello corpus".getBytes());
        mockMvc.perform(multipart("/api/v1/admin/rag/corpora/" + CORPUS_KEY + "/import")
                        .file(file)
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imported[0]").value("demo.txt"));

        org.mockito.Mockito.doThrow(new cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException(
                        "MANAGED 语料不支持整库 rebuild，请使用 documents/* 文件动作: " + key))
                .when(ragCorpusAdminService).requestRebuild(key, false);
        mockMvc.perform(post("/api/v1/admin/rag/corpora/" + CORPUS_KEY + "/rebuild")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isConflict());

        RagSearchRequest searchBody = new RagSearchRequest();
        searchBody.setCorpus(CORPUS_KEY);
        searchBody.setQuery("hello");
        searchBody.setTopK(3);
        mockMvc.perform(post("/api/v1/admin/rag/search")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(searchBody)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hitCount").value(1))
                .andExpect(jsonPath("$.source").value("VECTOR"));

        mockMvc.perform(get("/api/v1/admin/rag/parsers")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extensions[0]").value("md"));

        InOrder order = inOrder(ragCorpusAdminService);
        order.verify(ragCorpusAdminService).createManagedCorpus(
                eq(CORPUS_KEY), eq("演示库"), any(), any(), any(), eq(5), any());
        order.verify(ragCorpusAdminService).importFile(eq(key), eq("demo.txt"), any(), any(Long.class));
        order.verify(ragCorpusAdminService).requestRebuild(key, false);
        order.verify(ragCorpusAdminService).search(eq(key), eq("hello"), any(), eq(3));
    }

    @Test
    void managedRebuildReturns409() throws Exception {
        CorpusKey key = CorpusKey.of(CORPUS_KEY);
        org.mockito.Mockito.doThrow(new cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException(
                        "MANAGED 语料不支持整库 rebuild，请使用 documents/* 文件动作: " + key))
                .when(ragCorpusAdminService).requestRebuild(key, false);

        mockMvc.perform(post("/api/v1/admin/rag/corpora/" + CORPUS_KEY + "/rebuild")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("conflict"));
    }

    @Test
    void rebuildReturns503WhenEmbeddingUnavailable() throws Exception {
        CorpusKey key = CorpusKey.of("manual");
        org.mockito.Mockito.doThrow(new cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException(
                "embedding unavailable; cannot rebuild corpus " + key))
                .when(ragCorpusAdminService).requestRebuild(key, false);

        mockMvc.perform(post("/api/v1/admin/rag/corpora/manual/rebuild")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("llm_unavailable"));
    }
}
