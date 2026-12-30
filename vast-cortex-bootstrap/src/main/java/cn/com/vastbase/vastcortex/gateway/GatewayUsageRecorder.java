package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyAuditSupport;
import cn.com.vastbase.vastcortex.llm.gateway.usage.JsonUsageParser;
import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsage;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.platform.usage.dto.GatewayUsageWriteRequest;
import cn.com.vastbase.vastcortex.platform.usage.model.UsageAuditConstants;
import cn.com.vastbase.vastcortex.platform.usage.service.GatewayUsageLogService;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageTokenSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * 网关用量挂钩：只采集元数据并入队，任何异常只 warn。
 */
@Component
public class GatewayUsageRecorder {

    private static final Logger logger = LoggerFactory.getLogger(GatewayUsageRecorder.class);

    private final GatewayUsageLogService usageLogService;
    private final ObjectMapper objectMapper;

    public GatewayUsageRecorder(
            @Autowired(required = false) GatewayUsageLogService usageLogService,
            ObjectMapper objectMapper) {
        this.usageLogService = usageLogService;
        this.objectMapper = objectMapper;
    }

    public Capture begin(HttpServletRequest request, String endpoint, String requestedAlias, boolean stream) {
        Capture capture = new Capture();
        capture.requestId = UUID.randomUUID().toString().replace("-", "");
        capture.startedAtMs = System.currentTimeMillis();
        capture.endpoint = endpoint;
        capture.requestedAlias = requestedAlias;
        capture.stream = stream;
        if (request != null) {
            capture.apiKeyId = ApiKeyAuditSupport.apiKeyIdOf(request);
            capture.apiKeyName = ApiKeyAuditSupport.projectOf(request);
        }
        return capture;
    }

    public void succeed(Capture capture, ModelConfig config, int httpStatus, TokenUsage usage) {
        finish(capture, config, UsageAuditConstants.STATUS_SUCCESS, httpStatus, null, usage);
    }

    public void fail(
            Capture capture,
            ModelConfig config,
            int httpStatus,
            String errorCode,
            TokenUsage usage) {
        finish(capture, config, UsageAuditConstants.STATUS_FAILED, httpStatus, errorCode, usage);
    }

    public void failFromEntity(Capture capture, ModelConfig config, ResponseEntity<byte[]> entity) {
        int status = entity == null ? 500 : entity.getStatusCode().value();
        TokenUsage usage = TokenUsage.empty();
        if (entity != null && entity.getBody() != null) {
            usage = UsageTokenSupport.normalize(JsonUsageParser.parse(objectMapper, entity.getBody()));
        }
        String code = status >= 400 ? "upstream_error" : null;
        String outcome = status >= 200 && status < 300
                ? UsageAuditConstants.STATUS_SUCCESS
                : UsageAuditConstants.STATUS_FAILED;
        finish(capture, config, outcome, status, code, usage);
    }

    public void failFromException(Capture capture, ModelConfig config, RuntimeException error) {
        int status = 500;
        String code = "internal_error";
        if (error instanceof VastCortexException vex) {
            status = vex.getErrorCode().getHttpStatus();
            code = vex.getErrorCode().name().toLowerCase();
        }
        fail(capture, config, status, code, TokenUsage.empty());
    }

    public TokenUsage parseUsage(byte[] payload) {
        return UsageTokenSupport.normalize(JsonUsageParser.parse(objectMapper, payload));
    }

    private void finish(
            Capture capture,
            ModelConfig config,
            String status,
            Integer httpStatus,
            String errorCode,
            TokenUsage usage) {
        if (capture == null || capture.recorded) {
            return;
        }
        capture.recorded = true;
        if (usageLogService == null) {
            return;
        }
        try {
            TokenUsage normalized = UsageTokenSupport.normalize(usage);
            GatewayUsageWriteRequest request = new GatewayUsageWriteRequest();
            request.setRequestId(capture.requestId);
            request.setApiKeyId(capture.apiKeyId);
            request.setApiKeyName(capture.apiKeyName);
            request.setEndpoint(capture.endpoint);
            request.setRequestedAlias(capture.requestedAlias);
            request.setStream(capture.stream);
            request.setStatus(status);
            request.setHttpStatus(httpStatus);
            request.setErrorCode(errorCode);
            request.setPromptTokens(UsageTokenSupport.promptTokens(normalized));
            request.setCompletionTokens(UsageTokenSupport.completionTokens(normalized));
            request.setTotalTokens(UsageTokenSupport.totalTokens(normalized));
            request.setLatencyMs((int) Math.max(0L, System.currentTimeMillis() - capture.startedAtMs));
            ModelConfig resolved = config != null ? config : capture.lastConfig;
            if (resolved != null) {
                config = resolved;
                String provider = config.getName();
                if (provider == null || provider.isBlank()) {
                    provider = config.getProviderId();
                }
                if (provider == null || provider.isBlank()) {
                    provider = config.getId();
                }
                request.setResolvedProvider(provider);
                request.setResolvedModel(config.getModel());
            }
            usageLogService.recordAsync(request);
        } catch (RuntimeException e) {
            logger.warn("gateway usage record skipped, requestId={}", capture.requestId, e);
        }
    }

    /**
     * 单次网关调用的记账草稿。
     */
    public static final class Capture {
        private String requestId;
        private long startedAtMs;
        private String apiKeyId;
        private String apiKeyName;
        private String endpoint;
        private String requestedAlias;
        private boolean stream;
        private boolean recorded;
        private ModelConfig lastConfig;

        public void setLastConfig(ModelConfig lastConfig) {
            this.lastConfig = lastConfig;
        }
    }
}
