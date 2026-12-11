package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.http.ProbeHttp;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.support.OcrUpstreamSupport;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.util.Map;

/**
 * OCR：登记形状校验 + 按 {@link OcrStyle} 真实连通探针。本进程不构建 ModelRuntime。
 */
@Component
public class OcrModelHandler implements ModelTypeHandler {

    private static final Logger log = LoggerFactory.getLogger(OcrModelHandler.class);

    private static final String NOT_IMPLEMENTED = "ocr is a remote connection; this process does not call it";

    private final HttpClient httpClient = ProbeHttp.createClient();

    @Override
    public ModelType type() {
        return ModelType.OCR;
    }

    @Override
    public void validate(ModelConfig cfg) {
        if (cfg == null) {
            throw new VastCortexBadRequestException("ocr model config is required");
        }
        if (cfg.getModelType() != ModelType.OCR) {
            throw new VastCortexBadRequestException(
                    "OcrModelHandler expects modelType=ocr, got " + cfg.getModelType());
        }
        if (StringUtils.isBlank(cfg.getBaseUrl())) {
            throw new VastCortexBadRequestException("ocr baseUrl is required");
        }
        if (StringUtils.isBlank(cfg.getModel())) {
            throw new VastCortexBadRequestException("ocr model is required");
        }
        UpstreamEndpoint.validateResolvable(cfg);
    }

    /**
     * 真探针：openai → 多模态 chat；multipart → 表单上传。
     */
    public ProbeAttempt probeConnectivity(ModelConfig cfg) {
        validate(cfg);
        String url = null;
        try {
            url = UpstreamEndpoint.forOcr(cfg).fullUrl();
            OcrStyle style = cfg.resolveOcrStyle();
            Map<String, String> headers = ProviderHeaders.mergeIntoOutbound(
                    cfg.getHeaders(), cfg.getApiKey());
            ProbeAttempt attempt;
            if (style.isOpenai()) {
                String json = OcrUpstreamSupport.buildOpenaiProbeJson(cfg.getModel());
                attempt = ProbeHttp.postJson(httpClient, url, json, headers, body -> {
                    if (OcrUpstreamSupport.openaiProbeBodyOk(body)) {
                        return ProbeAttempt.ok(null);
                    }
                    String preview = OcrUpstreamSupport.probeBodyPreview(body);
                    String detail = preview.isEmpty()
                            ? "ocr chat.completion missing choices/message"
                            : "ocr chat.completion missing choices/message: " + preview;
                    return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, detail);
                });
            } else {
                OcrUpstreamSupport.MultipartPayload multipart =
                        OcrUpstreamSupport.buildProbeMultipart(cfg.resolveMultipartField());
                attempt = postMultipart(url, multipart, headers);
            }
            if (!attempt.isSuccess()) {
                log.warn("ocr probe failed: modelId={}, style={}, url={}, status={}, detail={}",
                        cfg.getId(), style.configValue(), url, attempt.getStatus(), attempt.getMessage());
            }
            return attempt;
        } catch (VastCortexBadRequestException e) {
            String detail = e.getMessage() == null ? "invalid ocr config" : e.getMessage();
            log.warn("ocr probe failed: modelId={}, url={}, detail={}", cfg.getId(), url, detail);
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, detail);
        } catch (IllegalArgumentException e) {
            log.warn("ocr probe failed: modelId={}, url={}, detail=invalid baseUrl", cfg.getId(), url);
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "invalid baseUrl");
        }
    }

    private ProbeAttempt postMultipart(String url,
                                       OcrUpstreamSupport.MultipartPayload multipart,
                                       Map<String, String> headers) {
        try {
            HttpUtils.HttpResult result = HttpUtils.postBytes(
                    httpClient,
                    url,
                    multipart.body(),
                    multipart.contentType(),
                    headers,
                    ProbeHttp.readTimeout());
            ProbeStatus mapped = ProbeHttp.failureStatusOrNull(result.getStatusCode());
            if (mapped != null) {
                return ProbeAttempt.failure(mapped, "HTTP " + result.getStatusCode());
            }
            OcrUpstreamSupport.MultipartEnvelopeResult envelope =
                    OcrUpstreamSupport.parseMultipartEnvelope(result.getBody());
            if (envelope.kind() == OcrUpstreamSupport.MultipartEnvelopeResult.Kind.BUSINESS_FAILURE) {
                return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE,
                        "upstream business error status=" + envelope.upstreamStatus()
                                + ": " + envelope.message());
            }
            if (envelope.kind() != OcrUpstreamSupport.MultipartEnvelopeResult.Kind.SUCCESS) {
                return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "unparseable ocr multipart response");
            }
            return ProbeAttempt.ok(null);
        } catch (HttpTimeoutException e) {
            return ProbeAttempt.failure(ProbeStatus.UNREACHABLE, "timeout");
        } catch (IOException e) {
            return ProbeAttempt.failure(ProbeStatus.UNREACHABLE, HttpUtils.exceptionMessage(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ProbeAttempt.failure(ProbeStatus.UNREACHABLE, "interrupted");
        }
    }

    @Override
    public ModelRuntime build(ModelConfig cfg) {
        throw new VastCortexBadRequestException(NOT_IMPLEMENTED);
    }

    @Override
    public ModelRuntime verify(ModelRuntime runtime) {
        throw new VastCortexBadRequestException(NOT_IMPLEMENTED);
    }
}
