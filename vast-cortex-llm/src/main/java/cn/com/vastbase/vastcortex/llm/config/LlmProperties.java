package cn.com.vastbase.vastcortex.llm.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * LLM 配置。管理面与 DB 为运行时真源。
 */
@ConfigurationProperties(prefix = "vast-cortex.llm")
public class LlmProperties {

    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(10);
    /** 与流水线总时限对齐：非流式整次生成硬顶（思考型模型常超过旧默认 5 分钟）。 */
    private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofMinutes(30);
    private static final Duration DEFAULT_STREAM_FIRST_BYTE_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration DEFAULT_STREAM_IDLE_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration DEFAULT_STREAM_MAX_DURATION = Duration.ofMinutes(30);
    private static final int DEFAULT_GATEWAY_ASYNC_POOL_SIZE = 64;
    private static final int DEFAULT_GATEWAY_RATE_LIMIT_PER_MINUTE = 0;
    private static final Duration DEFAULT_GATEWAY_FAILOVER_COOLDOWN = Duration.ofSeconds(10);

    /** API Key 加密主密钥（Base64，AES-256，解码后 32 字节）；可选，空则由平台落库生成。 */
    private String cryptoKey = "";

    /** OpenAI 兼容 HTTP 建连超时。 */
    private Duration connectTimeout = DEFAULT_CONNECT_TIMEOUT;

    /** 非流式读完整响应超时；流式请求头（首字节）另见 streamFirstByteTimeout。 */
    private Duration readTimeout = DEFAULT_READ_TIMEOUT;

    /** 流式：等到上游响应头 / 首字节的超时。 */
    private Duration streamFirstByteTimeout = DEFAULT_STREAM_FIRST_BYTE_TIMEOUT;

    /** 流式：两次读 body 之间的空闲超时，防止挂死占用线程。 */
    private Duration streamIdleTimeout = DEFAULT_STREAM_IDLE_TIMEOUT;

    /**
     * 流式拷贝总时长上限（MVC 异步超时），与首字节、空闲超时相互独立；
     * 不按 readTimeout 等其它超时推算。空闲中断由网关内 watchdog 负责。
     */
    private Duration streamMaxDuration = DEFAULT_STREAM_MAX_DURATION;

    /** 模型网关异步拷贝线程池大小（StreamingResponseBody）。 */
    private int gatewayAsyncPoolSize = DEFAULT_GATEWAY_ASYNC_POOL_SIZE;

    /**
     * 按项目（API Key 名）每分钟请求上限；{@code 0} 表示不限流。
     * 这是入口 RPM，与上游 429 不是同一层限流。
     */
    private int gatewayRateLimitPerMinute = DEFAULT_GATEWAY_RATE_LIMIT_PER_MINUTE;

    /**
     * HTTP 网关 failover 冷却：连接失败 / 5xx / 429 后，该 {@code ModelConfig.id} 被跳过的时长。
     * {@code <=0} 表示关闭冷却。
     */
    private Duration gatewayFailoverCooldown = DEFAULT_GATEWAY_FAILOVER_COOLDOWN;

    /** Chat 专用重试（OpenAiChatModel / 在线改写调用）。 */
    private final Chat chat = new Chat();

    /** Embedding 专用重试（ingest / 探针 / 检索 query embed 共用）。 */
    private final Embedding embedding = new Embedding();

    public String getCryptoKey() {
        return cryptoKey;
    }

    public void setCryptoKey(String cryptoKey) {
        this.cryptoKey = cryptoKey;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(Duration readTimeout) {
        this.readTimeout = readTimeout;
    }

    public Duration getStreamFirstByteTimeout() {
        return streamFirstByteTimeout;
    }

    public void setStreamFirstByteTimeout(Duration streamFirstByteTimeout) {
        this.streamFirstByteTimeout = streamFirstByteTimeout;
    }

    public Duration getStreamIdleTimeout() {
        return streamIdleTimeout;
    }

    public void setStreamIdleTimeout(Duration streamIdleTimeout) {
        this.streamIdleTimeout = streamIdleTimeout;
    }

    public Duration getStreamMaxDuration() {
        return streamMaxDuration;
    }

    public void setStreamMaxDuration(Duration streamMaxDuration) {
        this.streamMaxDuration = streamMaxDuration;
    }

    public int getGatewayAsyncPoolSize() {
        return gatewayAsyncPoolSize;
    }

    public void setGatewayAsyncPoolSize(int gatewayAsyncPoolSize) {
        if (gatewayAsyncPoolSize < 1) {
            throw new IllegalArgumentException("gateway-async-pool-size must be >= 1");
        }
        this.gatewayAsyncPoolSize = gatewayAsyncPoolSize;
    }

    public int getGatewayRateLimitPerMinute() {
        return gatewayRateLimitPerMinute;
    }

    public void setGatewayRateLimitPerMinute(int gatewayRateLimitPerMinute) {
        if (gatewayRateLimitPerMinute < 0) {
            throw new IllegalArgumentException("gateway-rate-limit-per-minute must be >= 0");
        }
        this.gatewayRateLimitPerMinute = gatewayRateLimitPerMinute;
    }

    public Duration getGatewayFailoverCooldown() {
        return gatewayFailoverCooldown;
    }

    public void setGatewayFailoverCooldown(Duration gatewayFailoverCooldown) {
        if (gatewayFailoverCooldown == null) {
            this.gatewayFailoverCooldown = DEFAULT_GATEWAY_FAILOVER_COOLDOWN;
            return;
        }
        this.gatewayFailoverCooldown = gatewayFailoverCooldown;
    }

    public Chat getChat() {
        return chat;
    }

    public Embedding getEmbedding() {
        return embedding;
    }

    /**
     * HTTP 重试参数。默认 max-attempts=3（含首次）；仅 5xx / 网络（Transient / ResourceAccess）可重试；
     * 4xx（含 429）走 Spring AI 默认 NonTransient，不重试。
     */
    public static class Retry {
        public static final int DEFAULT_MAX_ATTEMPTS = 3;
        public static final Duration DEFAULT_INITIAL_INTERVAL = Duration.ofSeconds(2);
        public static final double DEFAULT_MULTIPLIER = 5.0;
        public static final Duration DEFAULT_MAX_INTERVAL = Duration.ofMinutes(3);

        private int maxAttempts = DEFAULT_MAX_ATTEMPTS;
        private Duration initialInterval = DEFAULT_INITIAL_INTERVAL;
        private double multiplier = DEFAULT_MULTIPLIER;
        private Duration maxInterval = DEFAULT_MAX_INTERVAL;

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            if (maxAttempts < 1) {
                throw new IllegalArgumentException("retry.max-attempts must be >= 1");
            }
            this.maxAttempts = maxAttempts;
        }

        public Duration getInitialInterval() {
            return initialInterval;
        }

        public void setInitialInterval(Duration initialInterval) {
            this.initialInterval = initialInterval;
        }

        public double getMultiplier() {
            return multiplier;
        }

        public void setMultiplier(double multiplier) {
            this.multiplier = multiplier;
        }

        public Duration getMaxInterval() {
            return maxInterval;
        }

        public void setMaxInterval(Duration maxInterval) {
            this.maxInterval = maxInterval;
        }
    }

    /**
     * Chat 相关配置。重试前缀 {@code vast-cortex.llm.chat.retry.*}。
     */
    public static class Chat {
        private final Retry retry = new Retry();

        public Retry getRetry() {
            return retry;
        }
    }

    /**
     * Embedding 相关配置。重试前缀 {@code vast-cortex.llm.embedding.retry.*}。
     */
    public static class Embedding {
        private final Retry retry = new Retry();

        public Retry getRetry() {
            return retry;
        }
    }
}
