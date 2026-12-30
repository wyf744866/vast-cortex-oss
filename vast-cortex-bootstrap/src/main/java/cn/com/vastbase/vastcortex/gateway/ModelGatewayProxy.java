package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.config.ModelGatewayExecutorConfiguration;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayFailoverCooldown;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayFailoverPolicy;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayRateLimiter;
import cn.com.vastbase.vastcortex.llm.gateway.usage.JsonUsageParser;
import cn.com.vastbase.vastcortex.llm.gateway.usage.SseUsageAccumulator;
import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsage;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import cn.com.vastbase.vastcortex.platform.usage.model.UsageAuditConstants;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageTokenSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 把本服务的 OpenAI 兼容请求转到系统模型别名对应的上游。上游地址和密钥不回传给调用方。
 *
 * <p>Failover：连接失败、上游 5xx 与 429 换下一条；其它 4xx 原样透传。
 * 触发 failover 的节点进入进程内冷却；过滤只在取得链之后、遍历之前。
 * 链耗尽时透传最后一次上游 HTTP 状态与 body（含 Retry-After），不改写成 503。
 * 流式：首字节与备选在网关线程池完成；成功分支响应头写回 HttpServletResponse、body 以裸
 * {@link StreamingResponseBody} 经 future 返回——MVC 异步重派发只认运行时类型，包进 ResponseEntity
 * 会因泛型擦除落错 handler 报 No converter 500（见 ModelGatewayController），空闲超时用 watchdog 关流；
 * failover 错误 body 的读取用同一 watchdog 设总时限，超时截断。
 * 只在响应头阶段决定是否换上游；body 开始后不切换。
 */
@Service
public class ModelGatewayProxy {

    private static final Logger log = LoggerFactory.getLogger(ModelGatewayProxy.class);

    private static final int COPY_BUFFER_BYTES = 8192;
    private static final int UPSTREAM_ERROR_BODY_LIMIT_BYTES = 64 * 1024;
    private static final String UPSTREAM_UNAVAILABLE = "upstream model unavailable";
    private static final String STREAM_FIELD = "stream";
    private static final String CACHE_CONTROL = "Cache-Control";
    private static final String NO_CACHE = "no-cache";
    private static final String ACCEL_BUFFERING = "X-Accel-Buffering";
    private static final String ACCEL_OFF = "no";
    private static final String DEFAULT_STREAM_CONTENT_TYPE = "text/event-stream";
    private static final String BODY_NOUN = "chat completions body";
    private static final int WATCHDOG_THREADS = 1;

    private final SystemModelService systemModelService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final GatewayRateLimiter rateLimiter;
    private final GatewayFailoverCooldown failoverCooldown;
    private final Executor gatewayExecutor;
    private final Duration readTimeout;
    private final Duration streamFirstByteTimeout;
    private final Duration streamIdleTimeout;
    private final int rateLimitPerMinute;
    private final ScheduledExecutorService watchdog;
    private final GatewayUsageRecorder usageRecorder;

    public ModelGatewayProxy(SystemModelService systemModelService,
                             ObjectMapper objectMapper,
                             LlmProperties llmProperties,
                             GatewayRateLimiter rateLimiter,
                             GatewayFailoverCooldown failoverCooldown,
                             @Qualifier(ModelGatewayExecutorConfiguration.GATEWAY_EXECUTOR_BEAN)
                             AsyncTaskExecutor gatewayExecutor) {
        this(
                systemModelService,
                objectMapper,
                llmProperties,
                rateLimiter,
                failoverCooldown,
                gatewayExecutor,
                null);
    }

    @Autowired
    public ModelGatewayProxy(SystemModelService systemModelService,
                             ObjectMapper objectMapper,
                             LlmProperties llmProperties,
                             GatewayRateLimiter rateLimiter,
                             GatewayFailoverCooldown failoverCooldown,
                             @Qualifier(ModelGatewayExecutorConfiguration.GATEWAY_EXECUTOR_BEAN)
                             AsyncTaskExecutor gatewayExecutor,
                             GatewayUsageRecorder usageRecorder) {
        this.systemModelService = systemModelService;
        this.objectMapper = objectMapper;
        this.rateLimiter = rateLimiter;
        this.failoverCooldown = failoverCooldown;
        this.gatewayExecutor = gatewayExecutor;
        this.usageRecorder = usageRecorder;
        this.readTimeout = llmProperties.getReadTimeout();
        this.streamFirstByteTimeout = llmProperties.getStreamFirstByteTimeout();
        this.streamIdleTimeout = llmProperties.getStreamIdleTimeout();
        this.rateLimitPerMinute = llmProperties.getGatewayRateLimitPerMinute();
        this.httpClient = GatewayProxySupport.newHttpClient(llmProperties.getConnectTimeout());
        this.watchdog = Executors.newScheduledThreadPool(WATCHDOG_THREADS, r -> {
            Thread t = new Thread(r, "model-gateway-watchdog");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void shutdown() {
        watchdog.shutdownNow();
    }

    /**
     * 流式成功分支经 future 返回裸 {@link StreamingResponseBody}（响应头已写回 response），
     * 由 StreamingResponseBodyReturnValueHandler 处理；非流式与流式 failover 透传返回
     * ResponseEntity<byte[]>。见 ModelGatewayController.complete 的泛型擦除说明。
     */
    public CompletableFuture<?> proxy(HttpServletRequest request, HttpServletResponse response) {
        GatewayUsageRecorder.Capture capture = usageRecorder == null
                ? null
                : usageRecorder.begin(request, UsageAuditConstants.ENDPOINT_CHAT, null, false);
        try {
            String project = GatewayProxySupport.projectAndRateLimit(request, rateLimiter, rateLimitPerMinute);

            byte[] raw = readBody(request);
            String alias = readAlias(raw);
            boolean stream = isStreaming(raw);
            if (usageRecorder != null) {
                capture = usageRecorder.begin(
                        request, UsageAuditConstants.ENDPOINT_CHAT, alias, stream);
            }
            // 按调用方项目解析：default/vision 可被项目覆盖指向场景别名；场景名调用与无覆盖时等同全局链
            List<ModelConfig> chain = systemModelService.gatewayChain(alias, project);
            if (chain.isEmpty()) {
                throw new VastCortexLLMUnavailableException("no model assigned for alias: " + alias);
            }
            List<ModelConfig> ordered = failoverCooldown.preferAvailable(chain);

            if (stream) {
                GatewayUsageRecorder.Capture streamCapture = capture;
                return CompletableFuture.supplyAsync(
                        () -> proxyStream(raw, alias, project, ordered, response, streamCapture),
                        gatewayExecutor);
            }
            Object result = iterateChain(raw, alias, project, ordered, false, response, capture);
            recordNonStreamResult(capture, result);
            return CompletableFuture.completedFuture(result);
        } catch (RuntimeException e) {
            if (usageRecorder != null) {
                usageRecorder.failFromException(capture, null, e);
            }
            throw e;
        }
    }

    private Object proxyStream(
            byte[] raw,
            String alias,
            String project,
            List<ModelConfig> ordered,
            HttpServletResponse response,
            GatewayUsageRecorder.Capture capture) {
        try {
            Object result = iterateChain(raw, alias, project, ordered, true, response, capture);
            if (result instanceof ResponseEntity<?>) {
                recordNonStreamResult(capture, result);
            }
            return result;
        } catch (RuntimeException e) {
            if (usageRecorder != null) {
                usageRecorder.failFromException(capture, null, e);
            }
            throw e;
        }
    }

    private Object iterateChain(byte[] raw,
                                String alias,
                                String project,
                                List<ModelConfig> chain,
                                boolean stream,
                                HttpServletResponse response,
                                GatewayUsageRecorder.Capture capture) {
        Object lastUpstream = null;
        ModelConfig lastConfig = null;
        VastCortexLLMUnavailableException lastConnect = null;
        for (ModelConfig config : chain) {
            try {
                byte[] body = GatewayProxySupport.rewriteModel(
                        objectMapper, raw, config.getModel(), BODY_NOUN);
                if (capture != null) {
                    capture.setLastConfig(config);
                }
                ForwardAttempt attempt = stream
                        ? forwardStream(body, config, alias, project, response, capture)
                        : forward(body, config, alias, project);
                if (attempt.shouldFailover()) {
                    failoverCooldown.mark(config.getId());
                    lastUpstream = attempt.response();
                    lastConfig = config;
                    // failover 分支恒为 ResponseEntity<byte[]>（流式成功分支直接 return，不会到这里）
                    int status = ((ResponseEntity<?>) lastUpstream).getStatusCode().value();
                    log.warn("model gateway failover: alias={}, upstream_model={}, status={}",
                            alias, config.getModel(), status);
                    continue;
                }
                if (stream && usageRecorder != null && attempt.response() instanceof StreamingResponseBody) {
                    // 流式终态在 copyWithIdleTimeout 结束时记账
                    return attempt.response();
                }
                return attempt.response();
            } catch (VastCortexLLMUnavailableException e) {
                if (capture != null) {
                    capture.setLastConfig(config);
                }
                failoverCooldown.mark(config.getId());
                lastConnect = e;
                lastConfig = config;
                log.warn("model gateway connect failed, will failover: alias={}, upstream_model={}",
                        alias, config.getModel(), e);
            }
        }
        if (lastUpstream != null) {
            if (stream && usageRecorder != null && lastUpstream instanceof ResponseEntity<?> entity) {
                @SuppressWarnings("unchecked")
                ResponseEntity<byte[]> typed = (ResponseEntity<byte[]>) entity;
                usageRecorder.failFromEntity(capture, lastConfig, typed);
            }
            return lastUpstream;
        }
        if (lastConnect != null) {
            throw lastConnect;
        }
        throw new VastCortexLLMUnavailableException(UPSTREAM_UNAVAILABLE);
    }

    private ForwardAttempt forwardStream(byte[] body, ModelConfig config, String alias, String project,
                                         HttpServletResponse response,
                                         GatewayUsageRecorder.Capture capture) {
        HttpRequest upstream = upstreamRequest(body, config, streamFirstByteTimeout).build();
        HttpResponse<InputStream> upstreamResponse;
        try {
            upstreamResponse = httpClient.send(upstream, HttpResponse.BodyHandlers.ofInputStream());
        } catch (Exception e) {
            throw new VastCortexLLMUnavailableException(UPSTREAM_UNAVAILABLE);
        }
        int status = upstreamResponse.statusCode();
        if (GatewayFailoverPolicy.shouldFailover(status)) {
            byte[] payload = readErrorBody(upstreamResponse.body());
            String contentType = GatewayProxySupport.headerOrNull(
                    upstreamResponse, GatewayProxySupport.CONTENT_TYPE_HEADER);
            String retryAfter = GatewayProxySupport.headerOrNull(
                    upstreamResponse, GatewayProxySupport.RETRY_AFTER_HEADER);
            return ForwardAttempt.failover(
                    GatewayProxySupport.passthroughResponse(status, payload, contentType, retryAfter));
        }
        MediaType mediaType = GatewayProxySupport.resolveMediaType(
                GatewayProxySupport.headerOrNull(upstreamResponse, GatewayProxySupport.CONTENT_TYPE_HEADER),
                DEFAULT_STREAM_CONTENT_TYPE);
        // 响应头直接写回 response（此时响应未提交，异步重派发后仍生效），不再依赖 ResponseEntity 承载
        response.setStatus(status);
        response.setContentType(mediaType.toString());
        response.setHeader(CACHE_CONTROL, NO_CACHE);
        response.setHeader(ACCEL_BUFFERING, ACCEL_OFF);
        InputStream upstreamBody = upstreamResponse.body();
        String upstreamModel = config.getModel();
        StreamingResponseBody streamBody = outputStream ->
                copyWithIdleTimeout(
                        upstreamBody, outputStream, project, alias, upstreamModel, status, config, capture);
        return ForwardAttempt.completed(streamBody);
    }

    private ForwardAttempt forward(byte[] body, ModelConfig config, String alias, String project) {
        HttpRequest upstream = upstreamRequest(body, config, readTimeout).build();
        try {
            HttpResponse<byte[]> upstreamResponse = httpClient.send(
                    upstream,
                    HttpResponse.BodyHandlers.ofByteArray());
            int status = upstreamResponse.statusCode();
            byte[] payload = upstreamResponse.body() == null ? new byte[0] : upstreamResponse.body();
            String contentType = GatewayProxySupport.headerOrNull(
                    upstreamResponse, GatewayProxySupport.CONTENT_TYPE_HEADER);
            String retryAfter = GatewayProxySupport.headerOrNull(
                    upstreamResponse, GatewayProxySupport.RETRY_AFTER_HEADER);
            if (GatewayFailoverPolicy.shouldFailover(status)) {
                return ForwardAttempt.failover(
                        GatewayProxySupport.passthroughResponse(status, payload, contentType, retryAfter));
            }
            TokenUsage usage = UsageTokenSupport.normalize(JsonUsageParser.parse(objectMapper, payload));
            logUsage(project, alias, config.getModel(), status, false, usage);
            return ForwardAttempt.completed(ResponseEntity.status(status)
                    .contentType(GatewayProxySupport.resolveMediaType(
                            contentType, GatewayProxySupport.DEFAULT_JSON_CONTENT_TYPE))
                    .body(payload));
        } catch (VastCortexBadRequestException | VastCortexLLMUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new VastCortexLLMUnavailableException(UPSTREAM_UNAVAILABLE);
        }
    }

    /**
     * 读 failover 场景的上游错误 body：限时限长，超时/超限截断。
     * 上游可能发完响应头后停滞，读取不能无限占用网关线程；错误 body 允许不完整。
     * watchdog 只武装一次，是总 deadline（不随数据到达重置）。
     */
    private byte[] readErrorBody(InputStream in) {
        if (in == null) {
            return new byte[0];
        }
        AtomicReference<ScheduledFuture<?>> deadlineFuture = new AtomicReference<>();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            armWatchdog(in, deadlineFuture, streamFirstByteTimeout.toMillis());
            byte[] chunk = new byte[COPY_BUFFER_BYTES];
            while (buffer.size() < UPSTREAM_ERROR_BODY_LIMIT_BYTES) {
                int read = in.read(chunk);
                if (read < 0) {
                    break;
                }
                int room = UPSTREAM_ERROR_BODY_LIMIT_BYTES - buffer.size();
                buffer.write(chunk, 0, Math.min(read, room));
            }
        } catch (Exception e) {
            // watchdog 超时关闭或上游读取失败：保留已读部分，不覆盖原失败原因
        } finally {
            cancelWatchdog(deadlineFuture);
            closeQuietly(in);
        }
        return buffer.toByteArray();
    }

    private void copyWithIdleTimeout(InputStream in,
                                     OutputStream out,
                                     String project,
                                     String alias,
                                     String upstreamModel,
                                     int status,
                                     ModelConfig config,
                                     GatewayUsageRecorder.Capture capture) throws IOException {
        SseUsageAccumulator usageAccumulator = new SseUsageAccumulator(objectMapper);
        AtomicReference<ScheduledFuture<?>> idleFuture = new AtomicReference<>();
        long idleMillis = streamIdleTimeout.toMillis();
        try (in) {
            byte[] buffer = new byte[COPY_BUFFER_BYTES];
            while (true) {
                // 每块数据读完后重新武装 = 空闲超时（区别于 readErrorBody 的一次性 deadline）
                armWatchdog(in, idleFuture, idleMillis);
                int read;
                try {
                    read = in.read(buffer);
                } finally {
                    cancelWatchdog(idleFuture);
                }
                if (read == -1) {
                    break;
                }
                usageAccumulator.accept(buffer, 0, read);
                out.write(buffer, 0, read);
                out.flush();
            }
            TokenUsage usage = UsageTokenSupport.normalize(usageAccumulator.snapshot());
            logUsage(project, alias, upstreamModel, status, true, usage);
            recordStreamTerminal(capture, config, status, true, usage);
        } catch (IOException e) {
            TokenUsage usage = UsageTokenSupport.normalize(usageAccumulator.snapshot());
            logUsage(project, alias, upstreamModel, status, true, usage);
            recordStreamTerminal(capture, config, status, false, usage);
            throw e;
        } finally {
            cancelWatchdog(idleFuture);
        }
    }

    private void recordNonStreamResult(GatewayUsageRecorder.Capture capture, Object result) {
        if (usageRecorder == null || capture == null) {
            return;
        }
        if (result instanceof ResponseEntity<?> entity) {
            Object body = entity.getBody();
            byte[] payload = body instanceof byte[] bytes ? bytes : new byte[0];
            int status = entity.getStatusCode().value();
            TokenUsage usage = usageRecorder.parseUsage(payload);
            if (status >= 200 && status < 300) {
                usageRecorder.succeed(capture, null, status, usage);
            } else {
                usageRecorder.fail(capture, null, status, "upstream_error", usage);
            }
        }
    }

    private void recordStreamTerminal(
            GatewayUsageRecorder.Capture capture,
            ModelConfig config,
            int status,
            boolean completed,
            TokenUsage usage) {
        if (usageRecorder == null) {
            return;
        }
        if (completed && status >= 200 && status < 300) {
            usageRecorder.succeed(capture, config, status, usage);
            return;
        }
        usageRecorder.fail(capture, config, status, completed ? "upstream_error" : "stream_aborted", usage);
    }

    private void armWatchdog(InputStream in,
                             AtomicReference<ScheduledFuture<?>> futureRef,
                             long delayMillis) {
        cancelWatchdog(futureRef);
        ScheduledFuture<?> future = watchdog.schedule(() -> closeQuietly(in), delayMillis, TimeUnit.MILLISECONDS);
        futureRef.set(future);
    }

    private static void cancelWatchdog(AtomicReference<ScheduledFuture<?>> futureRef) {
        ScheduledFuture<?> future = futureRef.getAndSet(null);
        if (future != null) {
            future.cancel(false);
        }
    }

    private HttpRequest.Builder upstreamRequest(byte[] body, ModelConfig config, Duration timeout) {
        String upstreamUrl = UpstreamEndpoint.forChat(config).fullUrl();
        HttpRequest.Builder upstream = HttpRequest.newBuilder(URI.create(upstreamUrl))
                .timeout(timeout)
                .header(GatewayProxySupport.CONTENT_TYPE_HEADER, GatewayProxySupport.DEFAULT_JSON_CONTENT_TYPE)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        GatewayProxySupport.applyBearer(upstream, config.getApiKey());
        GatewayProxySupport.applyExtraHeaders(upstream, config.getHeaders());
        return upstream;
    }

    private boolean isStreaming(byte[] raw) {
        try {
            JsonNode node = objectMapper.readTree(raw);
            JsonNode stream = node.get(STREAM_FIELD);
            return stream != null && stream.asBoolean(false);
        } catch (Exception e) {
            return false;
        }
    }

    private static void logUsage(String project,
                                 String alias,
                                 String upstreamModel,
                                 int status,
                                 boolean stream,
                                 TokenUsage usage) {
        Integer promptTokens = usage == null ? null : usage.getPromptTokens();
        Integer completionTokens = usage == null ? null : usage.getCompletionTokens();
        Integer totalTokens = usage == null ? null : usage.getTotalTokens();
        log.info(
                "model gateway: project={}, alias={}, upstream_model={}, status={}, stream={},"
                        + " prompt_tokens={}, completion_tokens={}, total_tokens={}",
                project == null ? "-" : project,
                alias,
                upstreamModel == null ? "-" : upstreamModel,
                status,
                stream,
                promptTokens == null ? "-" : promptTokens,
                completionTokens == null ? "-" : completionTokens,
                totalTokens == null ? "-" : totalTokens);
    }

    private static void closeQuietly(InputStream in) {
        if (in == null) {
            return;
        }
        try {
            in.close();
        } catch (Exception ignored) {
            // 上游失败后只为释放连接，关闭异常不覆盖原失败原因
        }
    }

    private String readAlias(byte[] raw) {
        if (raw == null || raw.length == 0) {
            throw new VastCortexBadRequestException("chat completions body is required");
        }
        try {
            JsonNode node = objectMapper.readTree(raw);
            if (!node.isObject()) {
                throw new VastCortexBadRequestException("chat completions body must be a JSON object");
            }
            JsonNode model = node.get("model");
            if (model == null || model.asText().isBlank()) {
                throw new VastCortexBadRequestException("model alias is required");
            }
            return model.asText();
        } catch (VastCortexBadRequestException e) {
            throw e;
        } catch (Exception e) {
            throw new VastCortexBadRequestException("invalid chat completions body");
        }
    }

    private byte[] readBody(HttpServletRequest request) {
        try {
            return request.getInputStream().readAllBytes();
        } catch (Exception e) {
            throw new VastCortexBadRequestException("invalid chat completions body");
        }
    }

    // response 为 Object：流式成功分支装裸 StreamingResponseBody，其余装 ResponseEntity<byte[]>
    private record ForwardAttempt(Object response, boolean failover) {

        static ForwardAttempt completed(Object response) {
            return new ForwardAttempt(response, false);
        }

        static ForwardAttempt failover(ResponseEntity<byte[]> response) {
            return new ForwardAttempt(response, true);
        }

        boolean shouldFailover() {
            return failover;
        }
    }
}
