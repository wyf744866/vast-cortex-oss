package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import io.agentscope.core.model.ModelHttpException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

/**
 * LLM 调用失败辅助：可读文案整理；模型侧瞬断 / 配置类拒绝升级为
 * {@link VastCortexLLMUnavailableException}，避免节点吞成对象 FAIL。
 * <p>
 * 识别通道：Spring AI {@link TransientAiException}，以及 AgentScope
 * {@link ModelHttpException} 的 HTTP 状态码（5xx；配置类 400/401/403/404/422）。
 * 读/连超时不升级，仍按对象 FAIL + {@link #describe} 文案处理。
 */
@Component
public class LlmFailureMessages {

    static final String TASK_ERROR_FALLBACK = "task error";
    private static final String LLM_UNAVAILABLE_FALLBACK = "LLM unavailable";
    private static final String CONNECT_TIMED_OUT_HINT = "connect timed out";
    private static final String READ_TIMED_OUT_HINT = "read timed out";
    /** 4xx 升级文案前缀：提示这是配置问题而非端点不可用，避免按瞬断误处置。 */
    private static final String REJECTED_BY_ENDPOINT_PREFIX = "LLM rejected request (config/param mismatch): ";
    /**
     * 配置类 4xx：参数不兼容 / 鉴权 / 端点错误。429 限流与 413 单对象超长是请求级问题，不升级。
     */
    private static final Set<Integer> CONFIG_REJECT_STATUS_CODES = Set.of(400, 401, 403, 404, 422);

    private final LlmProperties llmProperties;

    public LlmFailureMessages(LlmProperties llmProperties) {
        this.llmProperties = llmProperties;
    }

    /**
     * 沿 cause 链识别超时根因；命中则返回规范超时文案，否则返回原 message（空则 fallback）。
     * <p>
     * 覆盖：{@link SocketTimeoutException}，以及 message 含读/连超时提示的 {@link ResourceAccessException}。
     */
    public String describe(Throwable error) {
        if (error == null) {
            return TASK_ERROR_FALLBACK;
        }
        SocketTimeoutException ste = findCause(error, SocketTimeoutException.class);
        if (ste != null) {
            return timeoutMessageForDetail(ste.getMessage());
        }
        ResourceAccessException rae = findCause(error, ResourceAccessException.class);
        if (rae != null && isTimeoutDetail(rae.getMessage())) {
            return timeoutMessageForDetail(rae.getMessage());
        }
        String msg = error.getMessage();
        if (msg == null || msg.isBlank()) {
            return TASK_ERROR_FALLBACK;
        }
        return msg;
    }

    /** 是否为读 / 连超时根因，判定与 {@link #describe} 共用（issue 类型赋 TIMEOUT 的依据）。 */
    public boolean isTimeout(Throwable error) {
        if (error == null) {
            return false;
        }
        if (findCause(error, SocketTimeoutException.class) != null) {
            return true;
        }
        ResourceAccessException rae = findCause(error, ResourceAccessException.class);
        return rae != null && isTimeoutDetail(rae.getMessage());
    }

    /**
     * 若 error 或其 cause 链含模型侧瞬断 / 配置类拒绝，抛出
     * {@link VastCortexLLMUnavailableException}；已是该类型则原样抛出；否则静默返回。
     * <p>
     * 超时 / 网络 {@link ResourceAccessException}、429/413 等请求级 4xx 不升级。
     * 无状态依赖：供 {@link cn.com.vastbase.vastcortex.llm.agentscope.AgentScopeTextCalls}
     * 在 block 出口统一收口，避免各节点散点漏挂。
     */
    public void rethrowIfTransientUnavailable(Throwable error) {
        rethrowIfModelSideUnavailable(error);
    }

    /**
     * 模型侧不可用升级（静态入口，供 AgentScope 调用层无 Spring 注入时使用）。
     */
    public static void rethrowIfModelSideUnavailable(Throwable error) {
        if (error == null) {
            return;
        }
        if (error instanceof VastCortexLLMUnavailableException unavailable) {
            throw unavailable;
        }
        TransientAiException marker = findCause(error, TransientAiException.class);
        if (marker != null) {
            String message = resolveUnavailableMessage(error, marker);
            throw new VastCortexLLMUnavailableException(message, error);
        }
        ModelHttpException http = findModelHttp(error);
        if (http == null || http.getStatusCode() == null) {
            return;
        }
        int status = http.getStatusCode();
        Throwable httpError = (Throwable) http;
        // 优先用带 status 的异常文案；ModelHttpException 无 getMessage，须经 Throwable
        String httpDetail = httpError.getMessage();
        if (status >= 500 && status <= 599) {
            String message = firstNonBlank(httpDetail, resolveUnavailableMessage(error, httpError));
            throw new VastCortexLLMUnavailableException(message, error);
        }
        if (CONFIG_REJECT_STATUS_CODES.contains(status)) {
            String detail = firstNonBlank(httpDetail, error.getMessage(), "HTTP " + status);
            throw new VastCortexLLMUnavailableException(REJECTED_BY_ENDPOINT_PREFIX + detail, error);
        }
    }

    private static String resolveUnavailableMessage(Throwable outer, Throwable marker) {
        String resolved = firstNonBlank(outer.getMessage(), marker.getMessage());
        return resolved != null ? resolved : LLM_UNAVAILABLE_FALLBACK;
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate;
            }
        }
        return null;
    }

    /** ResourceAccessException 的 message 是否为读 / 连超时提示。 */
    private static boolean isTimeoutDetail(String rawDetail) {
        String detail = rawDetail == null ? "" : rawDetail.toLowerCase(Locale.ROOT);
        return detail.contains(CONNECT_TIMED_OUT_HINT) || detail.contains(READ_TIMED_OUT_HINT);
    }

    private String timeoutMessageForDetail(String rawDetail) {
        String detail = rawDetail == null ? "" : rawDetail.toLowerCase(Locale.ROOT);
        if (detail.contains(CONNECT_TIMED_OUT_HINT)) {
            return "LLM connect timed out after " + formatDuration(llmProperties.getConnectTimeout());
        }
        return "LLM read timed out after " + formatDuration(llmProperties.getReadTimeout());
    }

    static ModelHttpException findModelHttp(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof ModelHttpException modelHttp) {
                return modelHttp;
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
        }
        return null;
    }

    static <T extends Throwable> T findCause(Throwable error, Class<T> type) {
        Throwable current = error;
        while (current != null) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
        }
        return null;
    }

    static String formatDuration(Duration duration) {
        if (duration == null) {
            return "unknown";
        }
        long millis = duration.toMillis();
        if (millis <= 0) {
            return "0s";
        }
        if (millis % 60_000 == 0) {
            return (millis / 60_000) + "m";
        }
        if (millis % 1_000 == 0) {
            return (millis / 1_000) + "s";
        }
        return millis + "ms";
    }
}
