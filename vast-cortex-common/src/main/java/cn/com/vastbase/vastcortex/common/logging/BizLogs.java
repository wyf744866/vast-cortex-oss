package cn.com.vastbase.vastcortex.common.logging;

import org.slf4j.Logger;
import org.slf4j.MDC;

import java.util.Map;
import java.util.function.Supplier;

/**
 * 业务日志辅助：MDC 传递与批量降噪。
 * <p>
 * 批量任务在 MDC 放入 {@link #JOB_ID} 后，进度类日志走 DEBUG，
 * 避免数百对象时 pipeline/node/LLM 摘要淹没控制面 INFO。
 */
public final class BizLogs {

    public static final String JOB_ID = "jobId";
    /** HTTP 请求级关联 ID，与访问日志 `trace_id` / Header {@code X-Trace-Id} 同源。 */
    public static final String TRACE_ID = "traceId";
    /** 业务 API Key 所属项目（创建时的 name）。 */
    public static final String API_KEY_PROJECT = "apiKeyProject";
    /** 业务 API Key id。 */
    public static final String API_KEY_ID = "apiKeyId";

    private BizLogs() {
    }

    /** 有 jobId（批量）→ DEBUG；否则 INFO。 */
    public static void progress(Logger log, String format, Object... args) {
        if (MDC.get(JOB_ID) != null) {
            log.debug(format, args);
        } else {
            log.info(format, args);
        }
    }

    /** 在指定 MDC 上下文中执行，结束后恢复原上下文。 */
    public static <T> T callWithMdc(Map<String, String> context, Supplier<T> action) {
        Map<String, String> previous = MDC.getCopyOfContextMap();
        if (context != null) {
            MDC.setContextMap(context);
        } else {
            MDC.clear();
        }
        try {
            return action.get();
        } finally {
            if (previous != null) {
                MDC.setContextMap(previous);
            } else {
                MDC.clear();
            }
        }
    }

    /**
     * 在节点异步线程等场景，把 state 里的 jobId 写回 MDC，供下游 LLM 日志降噪与 pattern 输出。
     */
    public static <T> T withJobId(String jobId, Supplier<T> action) {
        if (jobId == null || jobId.isBlank()) {
            return action.get();
        }
        String previous = MDC.get(JOB_ID);
        MDC.put(JOB_ID, jobId);
        try {
            return action.get();
        } finally {
            if (previous != null) {
                MDC.put(JOB_ID, previous);
            } else {
                MDC.remove(JOB_ID);
            }
        }
    }

    /** 同 {@link #withJobId(String, Supplier)}，无返回值场景。 */
    public static void withJobId(String jobId, Runnable action) {
        withJobId(jobId, () -> {
            action.run();
            return null;
        });
    }
}
