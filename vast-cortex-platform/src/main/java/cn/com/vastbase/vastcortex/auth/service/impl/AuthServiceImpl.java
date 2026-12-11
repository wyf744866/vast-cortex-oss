package cn.com.vastbase.vastcortex.auth.service.impl;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.mapper.AdminUserMapper;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.auth.model.AdminMeProfile;
import cn.com.vastbase.vastcortex.auth.model.AuthLoginResult;
import cn.com.vastbase.vastcortex.auth.service.AuthService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.auth.support.AdminPasswordRules;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * {@link AuthService} 默认实现。
 */
@Service
public class AuthServiceImpl implements AuthService {

    private final AdminUserMapper adminUserMapper;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;

    public AuthServiceImpl(AdminUserMapper adminUserMapper, JwtService jwtService) {
        this.adminUserMapper = adminUserMapper;
        this.jwtService = jwtService;
        this.passwordEncoder = new BCryptPasswordEncoder();
    }

    private AdminUser findActiveByUsername(String username) {
        return adminUserMapper.selectOne(Wrappers.<AdminUser>lambdaQuery()
                .eq(AdminUser::getUsername, username)
                .isNull(AdminUser::getDeletedAt));
    }

    @Override
    public AuthLoginResult login(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        AdminUser user = findActiveByUsername(username.trim());
        if (user == null) {
            // 仍跑一次 BCrypt matches，抹平与「用户存在」路径的耗时差，降低用户枚举风险
            passwordEncoder.matches(password, AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD_HASH);
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        if (!UserStatus.ACTIVE.getCode().equals(user.getStatus())) {
            passwordEncoder.matches(password, AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD_HASH);
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        Instant loginAt = Instant.now();
        adminUserMapper.update(null, Wrappers.<AdminUser>lambdaUpdate()
                .set(AdminUser::getLastLoginAt, loginAt)
                .eq(AdminUser::getId, user.getId()));
        String token = jwtService.issueToken(user.getId(), user.getPasswordHash());
        return new AuthLoginResult(token, isDefaultPresentedPassword(password));
    }

    @Override
    public void changePassword(String username, String oldPassword, String newPassword) {
        if (username == null || username.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        if (!AdminPasswordRules.isUtf8ByteLengthValid(newPassword)) {
            throw new VastCortexBadRequestException(AdminPasswordRules.MESSAGE_LENGTH_INVALID);
        }
        AdminUser user = findActiveByUsername(username.trim());
        if (user == null) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        if (oldPassword == null || !passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new VastCortexBadRequestException(AdminPasswordRules.MESSAGE_OLD_INCORRECT);
        }
        if (newPassword.equals(oldPassword)) {
            throw new VastCortexBadRequestException(AdminPasswordRules.MESSAGE_UNCHANGED);
        }
        String newHash = passwordEncoder.encode(newPassword);
        int updated = adminUserMapper.update(null, Wrappers.<AdminUser>lambdaUpdate()
                .set(AdminUser::getPasswordHash, newHash)
                .eq(AdminUser::getId, user.getId()));
        if (updated <= 0) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        jwtService.onPasswordChanged(user.getId(), newHash);
    }

    @Override
    public AdminMeProfile getProfile(String username) {
        if (username == null || username.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        AdminUser user = findActiveByUsername(username.trim());
        if (user == null) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        return toProfile(user);
    }

    @Override
    public AdminMeProfile getProfile(AdminUser user) {
        if (user == null || user.getUsername() == null || user.getUsername().isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        return toProfile(user);
    }

    private AdminMeProfile toProfile(AdminUser user) {
        String display = user.getDisplayName();
        if (display == null || display.isBlank()) {
            display = user.getUsername();
        }
        return new AdminMeProfile(
                user.getId(),
                user.getUsername(),
                display,
                user.getRole(),
                isDefaultPasswordHash(user.getPasswordHash()));
    }

    private static boolean isDefaultPresentedPassword(String presentedPassword) {
        return AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD.equals(presentedPassword);
    }

    private boolean isDefaultPasswordHash(String passwordHash) {
        if (passwordHash == null || passwordHash.isBlank()) {
            return false;
        }
        if (AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD_HASH.equals(passwordHash)) {
            return true;
        }
        return passwordEncoder.matches(AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD, passwordHash);
    }
}
