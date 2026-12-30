package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayRateLimiter;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsage;
import cn.com.vastbase.vastcortex.llm.support.OcrUpstreamSupport;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import cn.com.vastbase.vastcortex.platform.usage.model.UsageAuditConstants;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * embedding / rerank / ocr 标准 path 代理：按项目解析系统别名，转发到解析后的上游完整地址。
 * OCR 对外固定 OpenAI 多模态；multipart 上游由中枢适配并归一为 chat.completion。
 */
@Service
public class InferenceGatewayProxy {

    private static final Logger log = LoggerFactory.getLogger(InferenceGatewayProxy.class);

    private static final int BODY_PREVIEW_MAX_CHARS = 512;
    private static final String BODY_NOUN = "request body";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private final SystemModelService systemModelService;
    private final GatewayRateLimiter rateLimiter;
    private final int rateLimitPerMinute;
    private final Duration readTimeout;
    private final HttpClient httpClient;
    private final GatewayUsageRecorder usageRecorder;

    public InferenceGatewayProxy(SystemModelService systemModelService,
                                 GatewayRateLimiter rateLimiter,
                                 LlmProperties llmProperties) {
        this(systemModelService, rateLimiter, llmProperties, null);
    }

    @Autowired
    public InferenceGatewayProxy(SystemModelService systemModelService,
                                 GatewayRateLimiter rateLimiter,
                                 LlmProperties llmProperties,
                                 GatewayUsageRecorder usageRecorder) {
        this.systemModelService = systemModelService;
        this.rateLimiter = rateLimiter;
        this.rateLimitPerMinute = llmProperties.getGatewayRateLimitPerMinute();
        this.readTimeout = llmProperties.getReadTimeout();
        this.httpClient = GatewayProxySupport.newHttpClient(llmProperties.getConnectTimeout());
        this.usageRecorder = usageRecorder;
    }

    public ResponseEntity<byte[]> proxyEmbeddings(HttpServletRequest request) {
        return meter(request, UsageAuditConstants.ENDPOINT_EMBEDDINGS, SystemModelAliases.EMBEDDING,
                capture -> forwardJson(
                        request, SystemModelAliases.EMBEDDING, ModelType.EMBEDDING, capture));
    }

    public ResponseEntity<byte[]> proxyRerank(HttpServletRequest request) {
        return meter(request, UsageAuditConstants.ENDPOINT_RERANK, SystemModelAliases.RERANK,
                capture -> forwardJson(request, SystemModelAliases.RERANK, ModelType.RERANK, capture));
    }

    public ResponseEntity<byte[]> proxyOcr(HttpServletRequest request) {
        return meter(request, UsageAuditConstants.ENDPOINT_OCR, SystemModelAliases.OCR, capture -> {
            String project = GatewayProxySupport.projectAndRateLimit(request, rateLimiter, rateLimitPerMinute);
            ModelConfig config = requireBound(SystemModelAliases.OCR, project, ModelType.OCR);
            if (capture != null) {
                capture.setLastConfig(config);
            }
            if (config.resolveOcrStyle().isOpenai()) {
                return forwardJsonAlreadyLimited(request, config, SystemModelAliases.OCR, ModelType.OCR);
            }
            return forwardOcrMultipart(request, config);
        });
    }

    private ResponseEntity<byte[]> meter(
            HttpServletRequest request,
            String endpoint,
            String alias,
            java.util.function.Function<GatewayUsageRecorder.Capture, ResponseEntity<byte[]>> action) {
        GatewayUsageRecorder.Capture capture = usageRecorder == null
                ? null
                : usageRecorder.begin(request, endpoint, alias, false);
        try {
            ResponseEntity<byte[]> response = action.apply(capture);
            if (usageRecorder != null) {
                int status = response.getStatusCode().value();
                TokenUsage usage = usageRecorder.parseUsage(response.getBody());
                if (status >= 200 && status < 300) {
                    usageRecorder.succeed(capture, null, status, usage);
                } else {
                    usageRecorder.fail(capture, null, status, "upstream_error", usage);
                }
            }
            return response;
        } catch (RuntimeException e) {
            if (usageRecorder != null) {
                usageRecorder.failFromException(capture, null, e);
            }
            throw e;
        }
    }

    private ResponseEntity<byte[]> forwardJson(
            HttpServletRequest request,
            String alias,
            ModelType expectedType,
            GatewayUsageRecorder.Capture capture) {
        String project = GatewayProxySupport.projectAndRateLimit(request, rateLimiter, rateLimitPerMinute);
        ModelConfig config = requireBound(alias, project, expectedType);
        if (capture != null) {
            capture.setLastConfig(config);
        }
        return forwardJsonAlreadyLimited(request, config, alias, expectedType);
    }

    private ResponseEntity<byte[]> forwardJsonAlreadyLimited(HttpServletRequest request,
                                                             ModelConfig config,
                                                             String alias,
                                                             ModelType expectedType) {
        byte[] outbound = GatewayProxySupport.rewriteModel(
                OBJECT_MAPPER, readBody(request), config.getModel(), BODY_NOUN);
        String upstreamUrl = UpstreamEndpoint.forType(config, expectedType).fullUrl();

        HttpRequest.Builder upstream = HttpRequest.newBuilder(URI.create(upstreamUrl))
                .timeout(readTimeout)
                .header(GatewayProxySupport.CONTENT_TYPE_HEADER, GatewayProxySupport.DEFAULT_JSON_CONTENT_TYPE)
                .POST(HttpRequest.BodyPublishers.ofByteArray(outbound));
        GatewayProxySupport.applyBearer(upstream, config.getApiKey());
        GatewayProxySupport.applyExtraHeaders(upstream, config.getHeaders());

        try {
            HttpResponse<byte[]> upstreamResponse = httpClient.send(
                    upstream.build(), HttpResponse.BodyHandlers.ofByteArray());
            int status = upstreamResponse.statusCode();
            byte[] payload = upstreamResponse.body() == null ? new byte[0] : upstreamResponse.body();
            String contentType = GatewayProxySupport.headerOrNull(
                    upstreamResponse, GatewayProxySupport.CONTENT_TYPE_HEADER);
            String retryAfter = GatewayProxySupport.headerOrNull(
                    upstreamResponse, GatewayProxySupport.RETRY_AFTER_HEADER);
            if (status >= 400) {
                log.warn("inference gateway upstream error: alias={}, url={}, requestBody={}, status={}, responseBody={}",
                        alias, upstreamUrl, preview(new String(outbound, StandardCharsets.UTF_8)),
                        status, preview(new String(payload, StandardCharsets.UTF_8)));
            }
            return GatewayProxySupport.passthroughResponse(status, payload, contentType, retryAfter);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("inference gateway upstream call failed: alias={}, url={}, requestBody={}, detail={}",
                    alias, upstreamUrl, preview(new String(outbound, StandardCharsets.UTF_8)),
                    HttpUtils.exceptionMessage(e));
            throw new VastCortexLLMUnavailableException(
                    "upstream " + alias + " call failed: " + HttpUtils.exceptionMessage(e), e);
        }
    }

    private ResponseEntity<byte[]> forwardOcrMultipart(HttpServletRequest request, ModelConfig config) {
        byte[] raw = readBody(request);
        Map<String, Object> root = JsonUtils.parseJsonObject(
                new String(raw, StandardCharsets.UTF_8));
        String imageUrl = OcrUpstreamSupport.firstImageUrl(root);
        OcrUpstreamSupport.DecodedImage image;
        try {
            image = OcrUpstreamSupport.decodeImageUrl(httpClient, imageUrl, readTimeout);
        } catch (IllegalArgumentException e) {
            throw new VastCortexBadRequestException("invalid OCR image url");
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new VastCortexLLMUnavailableException(
                    "failed to resolve OCR image: " + HttpUtils.exceptionMessage(e), e);
        }

        OcrUpstreamSupport.MultipartPayload multipart = OcrUpstreamSupport.buildMultipart(
                config.resolveMultipartField(),
                image.bytes(),
                image.filename(),
                image.contentType());
        String upstreamUrl = UpstreamEndpoint.forOcr(config).fullUrl();

        HttpRequest.Builder upstream = HttpRequest.newBuilder(URI.create(upstreamUrl))
                .timeout(readTimeout)
                .header(GatewayProxySupport.CONTENT_TYPE_HEADER, multipart.contentType())
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipart.body()));
        GatewayProxySupport.applyBearer(upstream, config.getApiKey());
        GatewayProxySupport.applyExtraHeaders(upstream, config.getHeaders());

        try {
            HttpResponse<byte[]> upstreamResponse = httpClient.send(
                    upstream.build(), HttpResponse.BodyHandlers.ofByteArray());
            int status = upstreamResponse.statusCode();
            byte[] payload = upstreamResponse.body() == null ? new byte[0] : upstreamResponse.body();
            String responseText = new String(payload, StandardCharsets.UTF_8);
            if (status >= 400) {
                log.warn("ocr multipart upstream error: url={}, status={}, responseBody={}",
                        upstreamUrl, status, preview(responseText));
                return GatewayProxySupport.passthroughResponse(
                        status, payload, GatewayProxySupport.DEFAULT_JSON_CONTENT_TYPE, null);
            }
            OcrUpstreamSupport.MultipartEnvelopeResult envelope =
                    OcrUpstreamSupport.parseMultipartEnvelope(responseText);
            if (envelope.kind() == OcrUpstreamSupport.MultipartEnvelopeResult.Kind.BUSINESS_FAILURE) {
                log.warn("ocr multipart business failure: url={}, upstreamStatus={}, message={}, responseBody={}",
                        upstreamUrl, envelope.upstreamStatus(), envelope.message(), preview(responseText));
                throw new VastCortexException(
                        VastCortexErrorCode.LLM_UPSTREAM_REJECTED,
                        "upstream ocr status=" + envelope.upstreamStatus() + ": " + envelope.message());
            }
            if (envelope.kind() != OcrUpstreamSupport.MultipartEnvelopeResult.Kind.SUCCESS) {
                log.warn("ocr multipart unparseable: url={}, responseBody={}",
                        upstreamUrl, preview(responseText));
                throw new VastCortexLLMUnavailableException("upstream ocr response unparseable");
            }
            byte[] normalized = OcrUpstreamSupport.toChatCompletionJson(config.getModel(), envelope.text())
                    .getBytes(StandardCharsets.UTF_8);
            return GatewayProxySupport.passthroughResponse(
                    200, normalized, GatewayProxySupport.DEFAULT_JSON_CONTENT_TYPE, null);
        } catch (VastCortexException e) {
            throw e;
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("ocr multipart upstream call failed: url={}, detail={}",
                    upstreamUrl, HttpUtils.exceptionMessage(e));
            throw new VastCortexLLMUnavailableException(
                    "upstream ocr call failed: " + HttpUtils.exceptionMessage(e), e);
        }
    }

    private ModelConfig requireBound(String alias, String project, ModelType expectedType) {
        Optional<ModelConfig> found = systemModelService.assignedForProject(alias, project);
        if (found.isEmpty() || !found.get().isEnabled()) {
            throw new VastCortexLLMUnavailableException("no model assigned for alias: " + alias);
        }
        ModelConfig config = found.get();
        if (config.getModelType() != expectedType) {
            throw new VastCortexLLMUnavailableException(
                    "alias " + alias + " bound to unexpected modelType=" + config.getModelType());
        }
        return config;
    }

    private static byte[] readBody(HttpServletRequest request) {
        try {
            return request.getInputStream().readAllBytes();
        } catch (IOException e) {
            throw new VastCortexLLMUnavailableException(
                    "failed to read request body: " + preview(e.getMessage()), e);
        }
    }

    private static String preview(String message) {
        if (message == null) {
            return "";
        }
        if (message.length() <= BODY_PREVIEW_MAX_CHARS) {
            return message;
        }
        return message.substring(0, BODY_PREVIEW_MAX_CHARS);
    }
}
