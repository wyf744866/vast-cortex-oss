package cn.com.vastbase.vastcortex.mcp.client.support;

import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * SDK 0.17.2 的 Streamable HTTP 对非 400/404 的失败只抛
 * {@code Failed to send message}，消息里没有状态码。包一层 JDK 客户端，把本次响应的
 * 4xx/5xx 记下来，供 {@link McpSdkExceptionTranslator} 还原 HTTP_ERROR / AUTH_FAILED。
 * <p>
 * 405 不记：官方传输把 GET 旁路 SSE 的 405 当成「没有独立事件流」，不是业务失败。
 * <p>
 * 按请求隔离：{@link HttpStatusCapture#begin()} 发 ticket，{@code send}/{@code sendAsync}
 * 入口把 ticket 闭包进 BodyHandler（HTTP 回调可能在别的线程），{@link HttpStatusCapture#consume(long)}
 * 只取本 ticket 的状态，缓存 client 上可并发 callTool。
 */
public final class StatusCapturingHttpClient extends HttpClient {

    /** SDK 用 405 表示服务端不提供旁路 SSE。 */
    private static final int SSE_STREAM_UNSUPPORTED_STATUS = 405;

    private final HttpClient delegate;
    private final HttpStatusCapture capture;

    public StatusCapturingHttpClient(HttpClient delegate, HttpStatusCapture capture) {
        this.delegate = delegate;
        this.capture = capture;
    }

    public HttpStatusCapture capture() {
        return capture;
    }

    @Override
    public Optional<CookieHandler> cookieHandler() {
        return delegate.cookieHandler();
    }

    @Override
    public Optional<Duration> connectTimeout() {
        return delegate.connectTimeout();
    }

    @Override
    public Redirect followRedirects() {
        return delegate.followRedirects();
    }

    @Override
    public Optional<ProxySelector> proxy() {
        return delegate.proxy();
    }

    @Override
    public SSLContext sslContext() {
        return delegate.sslContext();
    }

    @Override
    public SSLParameters sslParameters() {
        return delegate.sslParameters();
    }

    @Override
    public Optional<Authenticator> authenticator() {
        return delegate.authenticator();
    }

    @Override
    public Version version() {
        return delegate.version();
    }

    @Override
    public Optional<Executor> executor() {
        return delegate.executor();
    }

    @Override
    public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler)
            throws IOException, InterruptedException {
        return delegate.send(request, wrap(responseBodyHandler));
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler) {
        return delegate.sendAsync(request, wrap(responseBodyHandler));
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request,
            HttpResponse.BodyHandler<T> responseBodyHandler,
            HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
        return delegate.sendAsync(request, wrap(responseBodyHandler), pushPromiseHandler);
    }

    private <T> HttpResponse.BodyHandler<T> wrap(HttpResponse.BodyHandler<T> handler) {
        Long ticket = capture.activeTicket();
        return responseInfo -> {
            if (ticket != null) {
                capture.record(ticket, responseInfo.statusCode());
            }
            return handler.apply(responseInfo);
        };
    }

    /**
     * 官方传输的 builder 只收 {@link HttpClient.Builder}，建连时还会再调一次
     * {@code connectTimeout}。这个包装把最终 {@code build()} 换成带状态捕获的客户端。
     */
    public static final class Builder implements HttpClient.Builder {

        private final HttpClient.Builder delegate;
        private final HttpStatusCapture capture;

        public Builder(HttpClient.Builder delegate, HttpStatusCapture capture) {
            this.delegate = delegate;
            this.capture = capture;
        }

        @Override
        public HttpClient.Builder cookieHandler(CookieHandler cookieHandler) {
            delegate.cookieHandler(cookieHandler);
            return this;
        }

        @Override
        public HttpClient.Builder connectTimeout(Duration duration) {
            delegate.connectTimeout(duration);
            return this;
        }

        @Override
        public HttpClient.Builder sslContext(SSLContext sslContext) {
            delegate.sslContext(sslContext);
            return this;
        }

        @Override
        public HttpClient.Builder sslParameters(SSLParameters sslParameters) {
            delegate.sslParameters(sslParameters);
            return this;
        }

        @Override
        public HttpClient.Builder executor(Executor executor) {
            delegate.executor(executor);
            return this;
        }

        @Override
        public HttpClient.Builder followRedirects(Redirect policy) {
            delegate.followRedirects(policy);
            return this;
        }

        @Override
        public HttpClient.Builder version(Version version) {
            delegate.version(version);
            return this;
        }

        @Override
        public HttpClient.Builder priority(int priority) {
            delegate.priority(priority);
            return this;
        }

        @Override
        public HttpClient.Builder proxy(ProxySelector proxySelector) {
            delegate.proxy(proxySelector);
            return this;
        }

        @Override
        public HttpClient.Builder authenticator(Authenticator authenticator) {
            delegate.authenticator(authenticator);
            return this;
        }

        @Override
        public HttpClient build() {
            return new StatusCapturingHttpClient(delegate.build(), capture);
        }
    }

    public static final class HttpStatusCapture {

        private final ConcurrentHashMap<Long, Integer> statuses = new ConcurrentHashMap<>();
        private final AtomicLong sequence = new AtomicLong();
        private final ThreadLocal<Long> activeTicket = new ThreadLocal<>();

        /**
         * 开始一次逻辑请求；返回的 ticket 须在结束时 {@link #consume(long)}。
         * 须在触发 SDK HTTP 的同一调用线程上调用，以便 {@code sendAsync} 入口闭包到 ticket。
         */
        public long begin() {
            long ticket = sequence.incrementAndGet();
            statuses.put(ticket, 0);
            activeTicket.set(ticket);
            return ticket;
        }

        Long activeTicket() {
            return activeTicket.get();
        }

        public void record(long ticket, int status) {
            if (status >= 400 && status != SSE_STREAM_UNSUPPORTED_STATUS) {
                statuses.put(ticket, status);
            }
        }

        public int consume(long ticket) {
            activeTicket.remove();
            Integer status = statuses.remove(ticket);
            if (status == null) {
                return 0;
            }
            return status;
        }
    }
}
