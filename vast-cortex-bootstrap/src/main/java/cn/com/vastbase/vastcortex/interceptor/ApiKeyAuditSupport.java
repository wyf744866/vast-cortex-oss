package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.common.logging.BizLogs;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;

/**
 * 业务 API Key 鉴权后写入请求属性与 MDC，供访问日志按项目审计。
 * {@code name} 即项目名（创建 Key 时填写）。
 */
public final class ApiKeyAuditSupport {

    public static final String ATTR_API_KEY_ID = "vastCortex.apiKeyId";
    public static final String ATTR_API_KEY_PROJECT = "vastCortex.apiKeyProject";

    private ApiKeyAuditSupport() {
    }

    public static void bind(HttpServletRequest request, ApiKeyRecord record) {
        if (record == null) {
            return;
        }
        request.setAttribute(ATTR_API_KEY_ID, record.getId());
        request.setAttribute(ATTR_API_KEY_PROJECT, record.getName());
        MDC.put(BizLogs.API_KEY_ID, record.getId());
        MDC.put(BizLogs.API_KEY_PROJECT, record.getName());
    }

    public static void clearMdc() {
        MDC.remove(BizLogs.API_KEY_ID);
        MDC.remove(BizLogs.API_KEY_PROJECT);
    }

    public static String projectOf(HttpServletRequest request) {
        Object value = request.getAttribute(ATTR_API_KEY_PROJECT);
        if (value instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    /** 鉴权后写入的 API Key id；未鉴权或非 Key 请求返回 {@code null}。 */
    public static String apiKeyIdOf(HttpServletRequest request) {
        Object value = request.getAttribute(ATTR_API_KEY_ID);
        if (value instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }
}
