package cn.com.vastbase.vastcortex.auth.service.impl;

import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.mapper.AdminUserMapper;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.auth.service.JwtPrincipal;
import cn.com.vastbase.vastcortex.auth.support.PasswordVersionCache;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JwtServiceImplTest {

    private static final String JWT_SECRET = "vast-cortex-test-jwt-secret-key-32b";
    private static final String HASH = "$2a$10$GIJIUnb7dsuDEX9zd95.7.pTQW..oLjChFCxr49TcqyQ8AlY7xkqq";
    private static final String NEW_HASH = "$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZabcde";

    private AdminUserMapper mapper;
    private JwtServiceImpl jwtService;

    @BeforeEach
    void setUp() {
        mapper = mock(AdminUserMapper.class);
        SecretKey key = Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8));
        jwtService = JwtServiceImpl.withKey(key, mapper, new PasswordVersionCache());
        when(mapper.selectById("admin")).thenReturn(activeSuperadmin());
    }

    @Test
    void everyCheckLoadsUserById() {
        String token = jwtService.issueToken("admin", HASH);

        JwtPrincipal first = jwtService.requirePrincipal(token);
        assertEquals("admin", first.userId());
        assertNotNull(first.user());
        assertNotNull(first.currentUser());
        assertEquals(UserRole.SUPERADMIN, first.currentUser().getRole());

        JwtPrincipal second = jwtService.requirePrincipal(token);
        assertEquals("admin", second.userId());
        assertNotNull(second.currentUser());

        verify(mapper, times(2)).selectById("admin");
    }

    @Test
    void passwordChangeInvalidatesOldJwt() {
        String token = jwtService.issueToken("admin", HASH);
        jwtService.requirePrincipal(token);

        AdminUser afterChange = activeSuperadmin();
        afterChange.setPasswordHash(NEW_HASH);
        when(mapper.selectById("admin")).thenReturn(afterChange);
        jwtService.onPasswordChanged("admin", NEW_HASH);

        VastCortexException stale = assertThrows(
                VastCortexException.class,
                () -> jwtService.requirePrincipal(token));
        assertEquals(VastCortexErrorCode.ADMIN_UNAUTHORIZED, stale.getErrorCode());
    }

    @Test
    void disabledUserRejected() {
        AdminUser disabled = activeSuperadmin();
        disabled.setStatus(UserStatus.DISABLED.getCode());
        when(mapper.selectById("admin")).thenReturn(disabled);

        String token = jwtService.issueToken("admin", HASH);
        VastCortexException ex = assertThrows(
                VastCortexException.class,
                () -> jwtService.requirePrincipal(token));
        assertEquals(VastCortexErrorCode.ADMIN_UNAUTHORIZED, ex.getErrorCode());
    }

    @Test
    void softDeletedUserRejected() {
        AdminUser deleted = activeSuperadmin();
        deleted.setDeletedAt(Instant.now());
        when(mapper.selectById("admin")).thenReturn(deleted);

        String token = jwtService.issueToken("admin", HASH);
        assertThrows(VastCortexException.class, () -> jwtService.requirePrincipal(token));
    }

    private static AdminUser activeSuperadmin() {
        AdminUser user = new AdminUser("admin", "admin", HASH);
        user.setRole(UserRole.SUPERADMIN.getCode());
        user.setDepartmentId("default");
        user.setStatus(UserStatus.ACTIVE.getCode());
        return user;
    }
}
