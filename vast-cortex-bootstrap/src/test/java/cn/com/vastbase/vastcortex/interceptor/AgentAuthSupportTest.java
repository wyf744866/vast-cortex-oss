package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * JWT 面：忽略客户端 X-Tenant-Id，userId 取 subject。
 */
class AgentAuthSupportTest {

    private final AgentAuthSupport support = new AgentAuthSupport();
    private final AgentProperties properties = new AgentProperties();

    @Test
    void ignoresClientTenantHeaderAndUsesSiteDefault() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AgentAuthAttributes.AUTH_MODE, AgentAuthAttributes.MODE_JWT);
        request.setAttribute(AgentAuthAttributes.JWT_SUBJECT, "u-1");
        request.addHeader(properties.getTenantIdHeader(), "other-tenant");
        request.addHeader(properties.getSessionIdHeader(), "s-1");

        AgentAuthSupport.AgentIdentity identity = support.resolve(request, properties);

        assertEquals("u-1", identity.userId());
        assertEquals("s-1", identity.sessionId());
        assertEquals(properties.getDefaultTenantId(), identity.tenantId());
    }
}
