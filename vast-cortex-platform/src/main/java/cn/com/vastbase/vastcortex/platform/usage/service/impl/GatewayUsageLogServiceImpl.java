package cn.com.vastbase.vastcortex.platform.usage.service.impl;

import cn.com.vastbase.vastcortex.platform.usage.dto.GatewayUsageWriteRequest;
import cn.com.vastbase.vastcortex.platform.usage.entity.GatewayUsageLog;
import cn.com.vastbase.vastcortex.platform.usage.mapper.GatewayUsageLogMapper;
import cn.com.vastbase.vastcortex.platform.usage.model.UsageAuditConstants;
import cn.com.vastbase.vastcortex.platform.usage.service.GatewayUsageLogService;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageAuditExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * 网关用量写入实现：校验元数据后异步 insert。
 */
@Service
public class GatewayUsageLogServiceImpl implements GatewayUsageLogService {

    private static final Logger logger = LoggerFactory.getLogger(GatewayUsageLogServiceImpl.class);
    private static final String KEY_PLAIN_PREFIX = "vc_";

    private final GatewayUsageLogMapper mapper;
    private final UsageAuditExecutors executors;

    public GatewayUsageLogServiceImpl(GatewayUsageLogMapper mapper, UsageAuditExecutors executors) {
        this.mapper = mapper;
        this.executors = executors;
    }

    @Override
    public void recordAsync(GatewayUsageWriteRequest request) {
        if (request == null) {
            return;
        }
        GatewayUsageWriteRequest copy = copyOf(request);
        executors.execute(() -> persistQuietly(copy));
    }

    private void persistQuietly(GatewayUsageWriteRequest request) {
        try {
            persist(request);
        } catch (RuntimeException e) {
            logger.warn("gateway usage persist failed, requestId={}", request.getRequestId(), e);
        }
    }

    private void persist(GatewayUsageWriteRequest request) {
        if (!UsageAuditConstants.isKnownEndpoint(request.getEndpoint())) {
            logger.warn("skip gateway usage with unknown endpoint={}", request.getEndpoint());
            return;
        }
        Instant now = Instant.now();
        GatewayUsageLog row = new GatewayUsageLog();
        String requestId = request.getRequestId();
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString().replace("-", "");
        }
        row.setRequestId(trimTo(requestId, 64));
        row.setApiKeyId(trimTo(request.getApiKeyId(), 64));
        row.setApiKeyName(sanitizeKeyName(request.getApiKeyName()));
        row.setEndpoint(request.getEndpoint());
        row.setRequestedAlias(trimTo(request.getRequestedAlias(), 64));
        row.setResolvedProvider(trimTo(request.getResolvedProvider(), 128));
        row.setResolvedModel(trimTo(request.getResolvedModel(), 128));
        row.setStream(Boolean.TRUE.equals(request.getStream()));
        String status = request.getStatus();
        if (!UsageAuditConstants.STATUS_SUCCESS.equals(status)
                && !UsageAuditConstants.STATUS_FAILED.equals(status)) {
            status = UsageAuditConstants.STATUS_FAILED;
        }
        row.setStatus(status);
        row.setHttpStatus(request.getHttpStatus());
        row.setErrorCode(trimTo(request.getErrorCode(), 64));
        row.setPromptTokens(nullIfMissing(request.getPromptTokens(), request));
        row.setCompletionTokens(nullIfMissing(request.getCompletionTokens(), request));
        row.setTotalTokens(nullIfMissing(request.getTotalTokens(), request));
        row.setLatencyMs(request.getLatencyMs());
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
    }

    private static Integer nullIfMissing(Integer value, GatewayUsageWriteRequest request) {
        if (request.getPromptTokens() == null
                && request.getCompletionTokens() == null
                && request.getTotalTokens() == null) {
            return null;
        }
        return value;
    }

    private static String sanitizeKeyName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String trimmed = name.trim();
        if (trimmed.startsWith(KEY_PLAIN_PREFIX)) {
            return null;
        }
        return trimTo(trimmed, 128);
    }

    private static String trimTo(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() <= max) {
            return trimmed;
        }
        return trimmed.substring(0, max);
    }

    private static GatewayUsageWriteRequest copyOf(GatewayUsageWriteRequest source) {
        GatewayUsageWriteRequest copy = new GatewayUsageWriteRequest();
        copy.setRequestId(source.getRequestId());
        copy.setApiKeyId(source.getApiKeyId());
        copy.setApiKeyName(source.getApiKeyName());
        copy.setEndpoint(source.getEndpoint());
        copy.setRequestedAlias(source.getRequestedAlias());
        copy.setResolvedProvider(source.getResolvedProvider());
        copy.setResolvedModel(source.getResolvedModel());
        copy.setStream(source.getStream());
        copy.setStatus(source.getStatus());
        copy.setHttpStatus(source.getHttpStatus());
        copy.setErrorCode(source.getErrorCode());
        copy.setPromptTokens(source.getPromptTokens());
        copy.setCompletionTokens(source.getCompletionTokens());
        copy.setTotalTokens(source.getTotalTokens());
        copy.setLatencyMs(source.getLatencyMs());
        return copy;
    }
}
