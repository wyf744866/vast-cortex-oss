package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UpstreamEndpointTest {

    @Test
    void autoEmbeddingAppendsV1() {
        UpstreamEndpoint.Parts parts = UpstreamEndpoint.forEmbedding(
                config("https://api.example.com", PathStyle.AUTO));
        assertEquals("https://api.example.com", parts.origin());
        assertEquals("/v1/embeddings", parts.path());
        assertEquals("https://api.example.com/v1/embeddings", parts.fullUrl());
    }

    @Test
    void plainEmbeddingDropsV1() {
        UpstreamEndpoint.Parts parts = UpstreamEndpoint.forEmbedding(
                config("http://10.0.0.8:8080", PathStyle.PLAIN));
        assertEquals("/embeddings", parts.path());
        assertEquals("http://10.0.0.8:8080/embeddings", parts.fullUrl());
    }

    @Test
    void absoluteEmbeddingSplitsOriginAndPath() {
        String full = "http://172.16.107.21:8001/v1/conmon-embeddings";
        UpstreamEndpoint.Parts parts = UpstreamEndpoint.forEmbedding(config(full, PathStyle.ABSOLUTE));
        assertEquals("http://172.16.107.21:8001", parts.origin());
        assertEquals("/v1/conmon-embeddings", parts.path());
        assertEquals(full, parts.fullUrl());
    }

    @Test
    void absoluteChatUsesFullUrl() {
        String full = "https://gw.example/api/custom-chat";
        UpstreamEndpoint.Parts parts = UpstreamEndpoint.forChat(config(full, PathStyle.ABSOLUTE));
        assertEquals(full, parts.fullUrl());
        assertEquals("https://gw.example", parts.origin());
        assertEquals("/api/custom-chat", parts.path());
    }

    @Test
    void autoChatAppendsV1() {
        assertEquals(
                "https://upstream.example/v1/chat/completions",
                UpstreamEndpoint.forChat(config("https://upstream.example", PathStyle.AUTO)).fullUrl());
    }

    @Test
    void versionedBaseChatDoesNotAppendAnotherV1() {
        assertEquals(
                "https://upstream.example/v4/chat/completions",
                UpstreamEndpoint.forChat(config("https://upstream.example/v4", PathStyle.AUTO)).fullUrl());
    }

    @Test
    void plainChatDoesNotAppendV1() {
        assertEquals(
                "https://upstream.example/chat/completions",
                UpstreamEndpoint.forChat(config("https://upstream.example", PathStyle.PLAIN)).fullUrl());
    }

    @Test
    void absoluteBareOriginUsesRootPath() {
        UpstreamEndpoint.Parts parts = UpstreamEndpoint.forEmbedding(
                config("http://host:8001", PathStyle.ABSOLUTE));
        assertEquals("http://host:8001", parts.origin());
        assertEquals("/", parts.path());
        assertEquals("http://host:8001", parts.fullUrl());
    }

    @Test
    void absoluteRelativeUrlRejected() {
        assertThrows(VastCortexBadRequestException.class,
                () -> UpstreamEndpoint.forEmbedding(config("v1/embeddings", PathStyle.ABSOLUTE)));
    }

    @Test
    void rerankAbsoluteUsesBaseUrl() {
        String full = "http://host:8001/v1/conmon-rerank";
        assertEquals(full, UpstreamEndpoint.forRerank(config(full, PathStyle.ABSOLUTE)).fullUrl());
    }

    @Test
    void rerankAutoKeepsV1Path() {
        assertEquals(
                "https://api.example.com/v1/rerank",
                UpstreamEndpoint.forRerank(config("https://api.example.com", PathStyle.AUTO)).fullUrl());
    }

    @Test
    void validateResolvableAcceptsAbsoluteBareOrigin() {
        ModelConfig cfg = config("http://host:8001", PathStyle.ABSOLUTE);
        cfg.setModelType(ModelType.EMBEDDING);
        UpstreamEndpoint.validateResolvable(cfg);
    }

    @Test
    void validateResolvableRejectsAbsoluteRelativeUrl() {
        ModelConfig cfg = config("v1/embeddings", PathStyle.ABSOLUTE);
        cfg.setModelType(ModelType.EMBEDDING);
        assertThrows(VastCortexBadRequestException.class, () -> UpstreamEndpoint.validateResolvable(cfg));
    }

    @Test
    void validateResolvableSkipsNonAbsolute() {
        ModelConfig cfg = config("http://host:8001", PathStyle.AUTO);
        cfg.setModelType(ModelType.EMBEDDING);
        UpstreamEndpoint.validateResolvable(cfg);
    }

    @Test
    void forTypeDispatchesByModelType() {
        ModelConfig emb = config("https://api.example.com", PathStyle.AUTO);
        assertEquals(
                "https://api.example.com/v1/embeddings",
                UpstreamEndpoint.forType(emb, ModelType.EMBEDDING).fullUrl());
        assertEquals(
                "https://api.example.com/v1/rerank",
                UpstreamEndpoint.forType(emb, ModelType.RERANK).fullUrl());
        assertEquals(
                "https://api.example.com/v1/chat/completions",
                UpstreamEndpoint.forType(emb, ModelType.CHAT).fullUrl());
    }

    @Test
    void forTypeOcrOpenaiJoinsChatCompletions() {
        ModelConfig cfg = config("http://host:8000", PathStyle.AUTO);
        cfg.setModelType(ModelType.OCR);
        cfg.setOcrStyle(OcrStyle.OPENAI);
        assertEquals(
                "http://host:8000/v1/chat/completions",
                UpstreamEndpoint.forType(cfg, ModelType.OCR).fullUrl());
    }

    @Test
    void forTypeOcrMultipartUsesFullUrl() {
        ModelConfig cfg = config("https://eis.example/open-api/1.0/cv/v1/base-ocr/invoke", PathStyle.AUTO);
        cfg.setModelType(ModelType.OCR);
        cfg.setOcrStyle(OcrStyle.MULTIPART);
        assertEquals(
                "https://eis.example/open-api/1.0/cv/v1/base-ocr/invoke",
                UpstreamEndpoint.forType(cfg, ModelType.OCR).fullUrl());
    }

    @Test
    void forOcrOpenaiJoinsCompatRootLikeChatAuto() {
        ModelConfig cfg = config("www.example.com", PathStyle.AUTO);
        cfg.setModelType(ModelType.OCR);
        cfg.setOcrStyle(OcrStyle.OPENAI);
        assertEquals(
                "www.example.com/v1/chat/completions",
                UpstreamEndpoint.forOcr(cfg).fullUrl());
    }

    @Test
    void forOcrMultipartRejectsNonAbsoluteBaseUrl() {
        ModelConfig multipart = config("www.example.com/invoke", PathStyle.AUTO);
        multipart.setModelType(ModelType.OCR);
        multipart.setOcrStyle(OcrStyle.MULTIPART);
        assertThrows(VastCortexBadRequestException.class, () -> UpstreamEndpoint.forOcr(multipart));
    }

    @Test
    void multipleTrailingSlashesTrimmedBeforeJoin() {
        assertEquals(
                "http://host:8000/v1/rerank",
                UpstreamEndpoint.forRerank(config("http://host:8000//", PathStyle.AUTO)).fullUrl());
    }

    private static ModelConfig config(String baseUrl, PathStyle pathStyle) {
        ModelConfig cfg = new ModelConfig();
        cfg.setBaseUrl(baseUrl);
        cfg.setPathStyle(pathStyle);
        return cfg;
    }
}
