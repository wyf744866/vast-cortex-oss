package cn.com.vastbase.vastcortex.auth.service.impl;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.auth.AdminAuthH2Support;
import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.mapper.AdminUserMapper;
import cn.com.vastbase.vastcortex.auth.model.AuthLoginResult;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.auth.support.AdminPasswordRules;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import javax.crypto.SecretKey;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

class AuthServiceImplTest {

    private static final String JWT_SECRET = "vast-cortex-test-jwt-secret-key-32b";

    private AdminUserMapper mapper;
    private JwtService jwtService;
    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        DataSource dataSource = AdminAuthH2Support.newDataSource();
        AdminAuthH2Support.createAdminUserTable(dataSource);
        AdminAuthH2Support.insertAdmin(dataSource, AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD_HASH);
        mapper = MybatisH2Support.mapper(dataSource, AdminUserMapper.class);
        SecretKey key = Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8));
        jwtService = JwtServiceImpl.withKey(key, mapper);
        authService = new AuthServiceImpl(mapper, jwtService);
    }

    private AdminUser findAdmin() {
        return mapper.selectOne(Wrappers.<AdminUser>lambdaQuery().eq(AdminUser::getUsername, "admin"));
    }

    @Test
    void loginWithSeededDefaultSetsPasswordChangeRecommended() {
        AuthLoginResult result = authService.login("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD);
        assertTrue(result.passwordChangeRecommended());
        jwtService.requireSubject(result.accessToken());
    }

    @Test
    void loginWithNonDefaultDoesNotRecommendPasswordChange() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        String customHash = encoder.encode("custom-pass");
        mapper.update(null, Wrappers.<AdminUser>lambdaUpdate()
                .set(AdminUser::getPasswordHash, customHash)
                .eq(AdminUser::getUsername, "admin"));

        AuthLoginResult result = authService.login("admin", "custom-pass");
        assertFalse(result.passwordChangeRecommended());
    }

    @Test
    void wrongOldPasswordFailsWithoutChangingHash() {
        AdminUser before = findAdmin();
        assertNotNull(before);
        String hashBefore = before.getPasswordHash();

        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> authService.changePassword("admin", "wrong-old", "newpass12"));
        assertEquals(VastCortexErrorCode.BAD_REQUEST, ex.getErrorCode());
        assertEquals(AdminPasswordRules.MESSAGE_OLD_INCORRECT, ex.getMessage());

        assertEquals(hashBefore, findAdmin().getPasswordHash());
    }

    @Test
    void changePasswordSucceedsAndOldJwtMustRelogin() {
        AuthLoginResult first = authService.login("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD);
        String oldToken = first.accessToken();
        jwtService.requireSubject(oldToken);

        authService.changePassword("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD, "newpass12");

        VastCortexException stale = assertThrows(
                VastCortexException.class,
                () -> jwtService.requireSubject(oldToken));
        assertEquals(VastCortexErrorCode.ADMIN_UNAUTHORIZED, stale.getErrorCode());

        VastCortexException oldPassword = assertThrows(
                VastCortexException.class,
                () -> authService.login("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD));
        assertEquals(VastCortexErrorCode.ADMIN_UNAUTHORIZED, oldPassword.getErrorCode());

        AuthLoginResult second = authService.login("admin", "newpass12");
        assertFalse(second.passwordChangeRecommended());
        jwtService.requireSubject(second.accessToken());
        assertNotEquals(oldToken, second.accessToken());
    }

    @Test
    void newPasswordShorterThanMinLengthRejected() {
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> authService.changePassword(
                        "admin",
                        AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD,
                        "short"));
        assertEquals(AdminPasswordRules.MESSAGE_LENGTH_INVALID, ex.getMessage());
        AuthLoginResult stillDefault = authService.login("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD);
        assertTrue(stillDefault.passwordChangeRecommended());
    }

    @Test
    void newPasswordAtMinUtf8BytesAccepted() {
        String min = "a".repeat(AdminPasswordRules.MIN_UTF8_BYTES);
        authService.changePassword("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD, min);
        assertFalse(authService.login("admin", min).passwordChangeRecommended());
    }

    @Test
    void multiBytePasswordRejectedWhenUtf8BytesExceedMax() {
        String tooLong = "测".repeat(25);
        assertEquals(25, tooLong.length());
        assertTrue(tooLong.getBytes(StandardCharsets.UTF_8).length > AuthConstants.ADMIN_PASSWORD_MAX_LENGTH);

        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> authService.changePassword(
                        "admin",
                        AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD,
                        tooLong));
        assertEquals(AdminPasswordRules.MESSAGE_LENGTH_INVALID, ex.getMessage());
        assertTrue(authService.login("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD)
                .passwordChangeRecommended());
    }

    @Test
    void maxUtf8ByteCjkPasswordAccepted() {
        String max = "测".repeat(24);
        assertEquals(AuthConstants.ADMIN_PASSWORD_MAX_LENGTH, max.getBytes(StandardCharsets.UTF_8).length);
        authService.changePassword("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD, max);
        assertFalse(authService.login("admin", max).passwordChangeRecommended());
    }

    @Test
    void sameOldAndNewPasswordRejectedWithoutWriting() {
        AdminUser before = findAdmin();
        assertNotNull(before);
        String hashBefore = before.getPasswordHash();

        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> authService.changePassword(
                        "admin",
                        AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD,
                        AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD));
        assertEquals(AdminPasswordRules.MESSAGE_UNCHANGED, ex.getMessage());
        assertEquals(hashBefore, findAdmin().getPasswordHash());
    }

    @Test
    void getProfileUsesProvidedUserWithoutLookup() {
        AdminUser user = findAdmin();
        assertNotNull(user);
        AdminUserMapper spyMapper = spy(mapper);
        AuthServiceImpl svc = new AuthServiceImpl(spyMapper, jwtService);

        assertTrue(svc.getProfile(user).passwordChangeRecommended());
        verify(spyMapper, never()).selectOne(any());
    }

    @Test
    void getProfileMirrorsDefaultPasswordHint() {
        assertTrue(authService.getProfile("admin").passwordChangeRecommended());
        authService.changePassword("admin", AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD, "newpass12");
        assertFalse(authService.getProfile("admin").passwordChangeRecommended());
    }
}
