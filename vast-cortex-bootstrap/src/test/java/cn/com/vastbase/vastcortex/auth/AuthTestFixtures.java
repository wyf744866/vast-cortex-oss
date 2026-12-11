package cn.com.vastbase.vastcortex.auth;

import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtPrincipal;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import org.mockito.Mockito;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.when;

/**
 * WebMvcTest 鉴权桩：固定 JWT / API Key 明文。
 */
public final class AuthTestFixtures {

    public static final String VALID_JWT = "valid-test-jwt";
    public static final String VALID_API_KEY = "vc_test_api_key_plain";
    public static final String VALID_API_KEY_PROJECT = "test-project";

    private AuthTestFixtures() {
    }

    public static AdminUser seededSuperadmin() {
        AdminUser user = new AdminUser("admin", "admin", "hash");
        user.setRole(UserRole.SUPERADMIN.getCode());
        user.setDepartmentId("default");
        user.setStatus(UserStatus.ACTIVE.getCode());
        user.setDisplayName("admin");
        return user;
    }

    public static JwtPrincipal principalFor(AdminUser user) {
        return new JwtPrincipal(user.getId(), user, CurrentUser.from(user));
    }

    public static void stubJwt(JwtService jwtService) {
        stubJwt(jwtService, seededSuperadmin());
    }

    public static void stubJwt(JwtService jwtService, AdminUser user) {
        JwtPrincipal principal = principalFor(user);
        when(jwtService.requirePrincipal(VALID_JWT)).thenReturn(principal);
        when(jwtService.requirePrincipal(argThat(t -> t != null && !VALID_JWT.equals(t))))
                .thenThrow(new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED));
        when(jwtService.requireSubject(VALID_JWT)).thenReturn(user.getId());
        when(jwtService.requireSubject(argThat(t -> t != null && !VALID_JWT.equals(t))))
                .thenThrow(new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED));
    }

    public static void stubApiKey(ApiKeyService apiKeyService) {
        when(apiKeyService.requireValid(any())).thenAnswer(invocation -> {
            String presented = invocation.getArgument(0);
            if (!VALID_API_KEY.equals(presented)) {
                throw new VastCortexException(VastCortexErrorCode.API_KEY_UNAUTHORIZED);
            }
            return new ApiKeyRecord("test-key-id", VALID_API_KEY_PROJECT, "vc_test_api", Instant.EPOCH);
        });
    }

    public static void stubApiKeyAcceptAny(ApiKeyService apiKeyService) {
        Mockito.when(apiKeyService.requireValid(any()))
                .thenReturn(new ApiKeyRecord("any-key-id", "any-project", "vc_any", Instant.EPOCH));
    }
}
