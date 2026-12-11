package cn.com.vastbase.vastcortex.gateway;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * OpenAI / Cohere-Jina 兼容的 embedding、rerank、ocr 代理入口（API Key）。
 */
@RestController
public class InferenceGatewayController {

    private final InferenceGatewayProxy inferenceGatewayProxy;

    public InferenceGatewayController(InferenceGatewayProxy inferenceGatewayProxy) {
        this.inferenceGatewayProxy = inferenceGatewayProxy;
    }

    @PostMapping("/v1/embeddings")
    public ResponseEntity<byte[]> embeddings(HttpServletRequest request) {
        return inferenceGatewayProxy.proxyEmbeddings(request);
    }

    @PostMapping("/v1/rerank")
    public ResponseEntity<byte[]> rerank(HttpServletRequest request) {
        return inferenceGatewayProxy.proxyRerank(request);
    }

    /**
     * OCR 代理。{@code /ocr} 供直 POST。调用方将 base_url 配成 {@code …/ocr} 时，
     * 会先补 {@code /v1} 再拼 {@code /chat/completions}，实际请求 {@code /ocr/v1/chat/completions}。
     * 路径不放在 {@code /v1} 下，避免调用方已有 {@code /v1} 时再拼一次，把 {@code ocr} 段丢掉。
     */
    @PostMapping({"/ocr", "/ocr/v1/chat/completions"})
    public ResponseEntity<byte[]> ocr(HttpServletRequest request) {
        return inferenceGatewayProxy.proxyOcr(request);
    }
}
