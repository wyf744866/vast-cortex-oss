package cn.com.vastbase.vastcortex.service;

import cn.com.vastbase.vastcortex.api.dto.RuntimeBundleResponse;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * inference 段按项目解析：覆盖下发 / 无覆盖走系统默认 / 失效覆盖为 null 不回退。
 */
@ExtendWith(MockitoExtension.class)
class RuntimeBundleServiceInferenceOverrideTest {

    @Mock
    private RemoteKnowledgeService remoteKnowledgeService;
    @Mock
    private RemoteMcpService remoteMcpService;
    @Mock
    private EvaluationService evaluationService;
    @Mock
    private SystemModelService systemModelService;
    @Mock
    private ConfigRevisionService configRevisionService;

    @InjectMocks
    private RuntimeBundleService runtimeBundleService;

    @Test
    void inferenceDiffersByProjectOverride() {
        when(configRevisionService.current()).thenReturn(2L);
        when(systemModelService.aliases()).thenReturn(List.of("default"));
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "ai-ops"))
                .thenReturn(Optional.of(endpoint("bge-m3")));
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "dts-prod"))
                .thenReturn(Optional.of(endpoint("text-embedding-v3")));
        for (String project : List.of("ai-ops", "dts-prod")) {
            when(systemModelService.assignedForProject(SystemModelAliases.RERANK, project))
                    .thenReturn(Optional.empty());
            when(systemModelService.assignedForProject(SystemModelAliases.OCR, project))
                    .thenReturn(Optional.empty());
        }

        RuntimeBundleResponse aiOps = runtimeBundleService.load("ai-ops", "http://localhost/v1");
        RuntimeBundleResponse dtsProd = runtimeBundleService.load("dts-prod", "http://localhost/v1");

        assertThat(aiOps.getInference().getEmbedding().getModel()).isEqualTo("bge-m3");
        assertThat(aiOps.getInference().getEmbedding().getUrl())
                .isEqualTo("https://example.invalid/v1/embeddings");
        assertThat(dtsProd.getInference().getEmbedding().getModel()).isEqualTo("text-embedding-v3");
    }

    @Test
    void absoluteRelativeUrlYieldsNullUrlWithoutFailingBundle() {
        when(configRevisionService.current()).thenReturn(4L);
        when(systemModelService.aliases()).thenReturn(List.of("default"));
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        ModelConfig badAbsolute = endpoint("bge-bad");
        badAbsolute.setBaseUrl("v1/conmon-embeddings");
        badAbsolute.setPathStyle(PathStyle.ABSOLUTE);
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "ai-ops"))
                .thenReturn(Optional.of(badAbsolute));
        when(systemModelService.assignedForProject(SystemModelAliases.RERANK, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "ai-ops"))
                .thenReturn(Optional.empty());

        RuntimeBundleResponse body = runtimeBundleService.load("ai-ops", "http://localhost/v1");
        assertThat(body.getRevision()).isEqualTo(4L);
        assertThat(body.getModels()).containsExactly("default");
        assertThat(body.getInference().getEmbedding().getModel()).isEqualTo("bge-bad");
        assertThat(body.getInference().getEmbedding().getUrl()).isNull();
    }

    @Test
    void absoluteBareOriginUrlIsOriginRoot() {
        when(configRevisionService.current()).thenReturn(5L);
        when(systemModelService.aliases()).thenReturn(List.of("default"));
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        ModelConfig bare = endpoint("bge-root");
        bare.setBaseUrl("http://172.16.107.21:8001");
        bare.setPathStyle(PathStyle.ABSOLUTE);
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "ai-ops"))
                .thenReturn(Optional.of(bare));
        when(systemModelService.assignedForProject(SystemModelAliases.RERANK, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "ai-ops"))
                .thenReturn(Optional.empty());

        RuntimeBundleResponse body = runtimeBundleService.load("ai-ops", "http://localhost/v1");
        assertThat(body.getInference().getEmbedding().getUrl())
                .isEqualTo("http://172.16.107.21:8001");
    }

    @Test
    void absoluteEmbeddingUrlEqualsBaseUrl() {
        when(configRevisionService.current()).thenReturn(3L);
        when(systemModelService.aliases()).thenReturn(List.of());
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        ModelConfig absolute = endpoint("bge-custom");
        absolute.setBaseUrl("http://172.16.107.21:8001/v1/conmon-embeddings");
        absolute.setPathStyle(PathStyle.ABSOLUTE);
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "ai-ops"))
                .thenReturn(Optional.of(absolute));
        when(systemModelService.assignedForProject(SystemModelAliases.RERANK, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "ai-ops"))
                .thenReturn(Optional.empty());

        RuntimeBundleResponse body = runtimeBundleService.load("ai-ops", "http://localhost/v1");
        assertThat(body.getInference().getEmbedding().getUrl())
                .isEqualTo("http://172.16.107.21:8001/v1/conmon-embeddings");
    }

    @Test
    void ocrEndpointIncludesFinalUrlAndStyle() {
        when(configRevisionService.current()).thenReturn(6L);
        when(systemModelService.aliases()).thenReturn(List.of());
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        ModelConfig ocr = endpoint("paddle-ocr");
        ocr.setModelType(ModelType.OCR);
        ocr.setBaseUrl("http://ocr.internal:9000/invoke");
        ocr.setOcrStyle(cn.com.vastbase.vastcortex.llm.model.OcrStyle.MULTIPART);
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.RERANK, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "ai-ops"))
                .thenReturn(Optional.of(ocr));

        RuntimeBundleResponse body = runtimeBundleService.load("ai-ops", "http://localhost/v1");
        assertThat(body.getInference().getOcr()).isNotNull();
        assertThat(body.getInference().getOcr().getModel()).isEqualTo("paddle-ocr");
        assertThat(body.getInference().getOcr().getBaseUrl()).isEqualTo("http://ocr.internal:9000/invoke");
        assertThat(body.getInference().getOcr().getUrl()).isEqualTo("http://ocr.internal:9000/invoke");
        assertThat(body.getInference().getOcr().getOcrStyle()).isEqualTo("multipart");
        assertThat(body.getInference().getOcr().getMultipartField()).isEqualTo("file");
    }

    @Test
    void legacyOcrWithoutExplicitStyleOmitsUrl() {
        when(configRevisionService.current()).thenReturn(7L);
        when(systemModelService.aliases()).thenReturn(List.of());
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        ModelConfig ocr = endpoint("legacy-ocr");
        ocr.setModelType(ModelType.OCR);
        ocr.setBaseUrl("http://ocr.internal:9000/invoke");
        ocr.setOcrStyle(null);
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.RERANK, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "ai-ops"))
                .thenReturn(Optional.of(ocr));

        RuntimeBundleResponse body = runtimeBundleService.load("ai-ops", "http://localhost/v1");
        assertThat(body.getInference().getOcr()).isNotNull();
        assertThat(body.getInference().getOcr().getUrl()).isNull();
        assertThat(body.getInference().getOcr().getOcrStyle()).isNull();
        assertThat(body.getInference().getOcr().getMultipartField()).isNull();
        assertThat(body.getInference().getOcr().getBaseUrl()).isEqualTo("http://ocr.internal:9000/invoke");
    }

    @Test
    void unusableOverrideYieldsNullWithoutFallback() {
        when(configRevisionService.current()).thenReturn(1L);
        when(systemModelService.aliases()).thenReturn(List.of());
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        // 覆盖行存在但返回空（模型被删/禁用）：该段为 null，不回退系统默认
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.RERANK, "ai-ops"))
                .thenReturn(Optional.empty());
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "ai-ops"))
                .thenReturn(Optional.empty());

        RuntimeBundleResponse body = runtimeBundleService.load("ai-ops", "http://localhost/v1");

        assertThat(body.getInference().getEmbedding()).isNull();
        assertThat(body.getInference().getRerank()).isNull();
        assertThat(body.getInference().getOcr()).isNull();
    }

    private static ModelConfig endpoint(String model) {
        ModelConfig config = new ModelConfig();
        config.setId(model);
        config.setModel(model);
        config.setModelType(ModelType.EMBEDDING);
        config.setBaseUrl("https://example.invalid");
        config.setApiKey("sk-plain");
        config.setEnabled(true);
        return config;
    }
}
