package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleGateInterceptorTest {

    private final RoleGateInterceptor interceptor = new RoleGateInterceptor();

    @RequireRoles(UserRole.SUPERADMIN)
    static class SaOnlyController {
        public void write() {
        }
    }

    @Test
    void apiKeyModeSkipsRoleCheck() throws Exception {
        HandlerMethod handler = new HandlerMethod(new SaOnlyController(), SaOnlyController.class.getMethod("write"));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/admin/models");
        request.setAttribute(AgentAuthAttributes.AUTH_MODE, AgentAuthAttributes.MODE_API_KEY);
        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), handler));
    }

    @Test
    void adminJwtForbiddenOnSuperadminOnly() throws Exception {
        HandlerMethod handler = new HandlerMethod(new SaOnlyController(), SaOnlyController.class.getMethod("write"));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/admin/models");
        request.setAttribute(AgentAuthAttributes.AUTH_MODE, AgentAuthAttributes.MODE_JWT);
        request.setAttribute(AgentAuthAttributes.CURRENT_USER, user(UserRole.ADMIN));
        VastCortexException ex = assertThrows(
                VastCortexException.class,
                () -> interceptor.preHandle(request, new MockHttpServletResponse(), handler));
        assertEquals(VastCortexErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void unlabeledAdminDefaultsToAdminPlus() throws Exception {
        class Unlabeled {
            public void save() {
            }
        }
        HandlerMethod handler = new HandlerMethod(new Unlabeled(), Unlabeled.class.getMethod("save"));
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/v1/admin/remote-knowledge/x");
        request.setAttribute(AgentAuthAttributes.AUTH_MODE, AgentAuthAttributes.MODE_JWT);
        request.setAttribute(AgentAuthAttributes.CURRENT_USER, user(UserRole.USER));
        VastCortexException ex = assertThrows(
                VastCortexException.class,
                () -> interceptor.preHandle(request, new MockHttpServletResponse(), handler));
        assertEquals(VastCortexErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    private static CurrentUser user(UserRole role) {
        AdminUser row = new AdminUser("u1", "u1", "hash");
        row.setRole(role.getCode());
        row.setDepartmentId("default");
        row.setStatus(UserStatus.ACTIVE.getCode());
        return CurrentUser.from(row);
    }
}
