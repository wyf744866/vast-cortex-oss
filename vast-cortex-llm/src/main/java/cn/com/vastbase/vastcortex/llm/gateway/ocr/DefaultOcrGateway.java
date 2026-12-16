package cn.com.vastbase.vastcortex.llm.gateway.ocr;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.OcrUpstreamSupport;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.http.HttpClient;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * 系统别名 {@code ocr} 的进程内调用：openai 多模态或 multipart，复用 {@link OcrUpstreamSupport}。
 */
@Component
public class DefaultOcrGateway implements OcrGateway {

    private static final Logger log = LoggerFactory.getLogger(DefaultOcrGateway.class);

    private static final int BODY_PREVIEW_MAX_CHARS = 256;

    private final SystemModelService systemModelService;
    private final HttpClient httpClient;

    public DefaultOcrGateway(SystemModelService systemModelService, LlmProperties llmProperties) {
        this.systemModelService = systemModelService;
        this.httpClient = HttpUtils.newClient(llmProperties.getConnectTimeout());
    }

    @Override
    public boolean available() {
        return assignedOcr().isPresent();
    }

    @Override
    public String recognize(byte[] imageBytes) {
        ModelConfig config = assignedOcr().orElseThrow(() ->
                new VastCortexLLMUnavailableException(OcrGatewayConstants.UNCONFIGURED_MESSAGE));
        if (imageBytes == null || imageBytes.length == 0) {
            throw new VastCortexBadRequestException("OCR image is empty");
        }
        String contentType = sniffContentType(imageBytes);
        try {
            if (config.resolveOcrStyle().isMultipart()) {
                return recognizeMultipart(config, imageBytes, contentType);
            }
            return recognizeOpenai(config, imageBytes, contentType);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VastCortexLLMUnavailableException("系统 OCR 调用被中断", e);
        } catch (IOException e) {
            throw new VastCortexLLMUnavailableException(
                    "系统 OCR 调用失败: " + HttpUtils.exceptionMessage(e), e);
        }
    }

    private Optional<ModelConfig> assignedOcr() {
        return systemModelService.assigned(SystemModelAliases.OCR)
                .filter(config -> config.isEnabled() && config.getModelType() == ModelType.OCR);
    }

    private String recognizeOpenai(ModelConfig config, byte[] imageBytes, String contentType)
            throws IOException, InterruptedException {
        String dataUrl = "data:" + contentType + ";base64,"
                + Base64.getEncoder().encodeToString(imageBytes);
        String json = OcrUpstreamSupport.buildOpenaiImageJson(
                config.getModel(),
                dataUrl,
                OcrGatewayConstants.RECOGNIZE_PROMPT,
                OcrGatewayConstants.OPENAI_MAX_TOKENS);
        String url = UpstreamEndpoint.forOcr(config).fullUrl();
        HttpUtils.HttpResult result = HttpUtils.postJson(
                httpClient,
                url,
                json,
                outboundHeaders(config),
                OcrGatewayConstants.READ_TIMEOUT);
        ensure2xx("ocr openai", url, result);
        String content = OcrUpstreamSupport.chatCompletionContent(result.getBody());
        if (content == null) {
            log.warn("ocr openai unparseable: url={}, body={}", url, preview(result.getBody()));
            throw new VastCortexLLMUnavailableException("系统 OCR 响应无法解析");
        }
        return content;
    }

    private String recognizeMultipart(ModelConfig config, byte[] imageBytes, String contentType)
            throws IOException, InterruptedException {
        OcrUpstreamSupport.MultipartPayload multipart = OcrUpstreamSupport.buildMultipart(
                config.resolveMultipartField(),
                imageBytes,
                filenameFor(contentType),
                contentType);
        String url = UpstreamEndpoint.forOcr(config).fullUrl();
        HttpUtils.HttpResult result = HttpUtils.postBytes(
                httpClient,
                url,
                multipart.body(),
                multipart.contentType(),
                outboundHeaders(config),
                OcrGatewayConstants.READ_TIMEOUT);
        ensure2xx("ocr multipart", url, result);
        OcrUpstreamSupport.MultipartEnvelopeResult envelope =
                OcrUpstreamSupport.parseMultipartEnvelope(result.getBody());
        if (envelope.kind() == OcrUpstreamSupport.MultipartEnvelopeResult.Kind.SUCCESS) {
            return envelope.text() == null ? "" : envelope.text();
        }
        log.warn("ocr multipart rejected: url={}, kind={}, message={}, body={}",
                url, envelope.kind(), envelope.message(), preview(result.getBody()));
        throw new VastCortexLLMUnavailableException("系统 OCR 响应无法解析");
    }

    private static Map<String, String> outboundHeaders(ModelConfig config) {
        return ProviderHeaders.mergeIntoOutbound(config.getHeaders(), config.getApiKey());
    }

    private static void ensure2xx(String kind, String url, HttpUtils.HttpResult result) {
        if (HttpUtils.is2xx(result.getStatusCode())) {
            return;
        }
        log.warn("{} upstream error: url={}, status={}, body={}",
                kind, url, result.getStatusCode(), preview(result.getBody()));
        throw new VastCortexLLMUnavailableException(
                "系统 OCR 调用失败: HTTP " + result.getStatusCode());
    }

    static String sniffContentType(byte[] bytes) {
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if (bytes.length >= 12
                && bytes[0] == 'R'
                && bytes[1] == 'I'
                && bytes[2] == 'F'
                && bytes[3] == 'F'
                && bytes[8] == 'W'
                && bytes[9] == 'E'
                && bytes[10] == 'B'
                && bytes[11] == 'P') {
            return "image/webp";
        }
        return "image/png";
    }

    private static String filenameFor(String contentType) {
        if ("image/jpeg".equals(contentType)) {
            return "image.jpg";
        }
        if ("image/webp".equals(contentType)) {
            return "image.webp";
        }
        return "image.png";
    }

    private static String preview(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        String trimmed = body.trim();
        if (trimmed.length() <= BODY_PREVIEW_MAX_CHARS) {
            return trimmed;
        }
        return trimmed.substring(0, BODY_PREVIEW_MAX_CHARS);
    }
}
