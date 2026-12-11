package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * 从控制台 JWT 鉴权属性与请求头解析 Agent 会话身份（仅「测一测」界面）。
 * JWT 面忽略客户端 {@code X-Tenant-Id}，固定站点缺省 tenant。
 */
@Component
public class AgentAuthSupport {

    public AgentIdentity resolve(HttpServletRequest request, AgentProperties properties) {
        AgentOwner owner = resolveOwner(request, properties);
        String sessionId = request.getHeader(properties.getSessionIdHeader());
        return new AgentIdentity(owner.userId(), sessionId, owner.tenantId());
    }

    /**
     * 仅解析 {@code (tenantId, userId)}，不要求 {@code X-Session-Id}（列表等端点使用）。
     * userId 取 JWT subject（平台用户 id）；tenantId 固定站点缺省。
     */
    public AgentOwner resolveOwner(HttpServletRequest request, AgentProperties properties) {
        String mode = (String) request.getAttribute(AgentAuthAttributes.AUTH_MODE);
        if (!AgentAuthAttributes.MODE_JWT.equals(mode)) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        Object subject = request.getAttribute(AgentAuthAttributes.JWT_SUBJECT);
        String userId = subject == null ? null : subject.toString();
        String tenantId = properties.getDefaultTenantId();
        return new AgentOwner(userId, tenantId);
    }

    public record AgentIdentity(String userId, String sessionId, String tenantId) {
    }

    public record AgentOwner(String userId, String tenantId) {
    }
}
