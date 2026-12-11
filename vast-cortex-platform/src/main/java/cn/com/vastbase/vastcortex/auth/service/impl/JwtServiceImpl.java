package cn.com.vastbase.vastcortex.auth.service.impl;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.mapper.AdminUserMapper;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.auth.service.JwtPrincipal;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.auth.support.JwtSigningKeyHolder;
import cn.com.vastbase.vastcortex.auth.support.PasswordVersion;
import cn.com.vastbase.vastcortex.auth.support.PasswordVersionCache;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;

/**
 * {@link JwtService} 默认实现。
 * <p>
 * JWT {@code sub} = 用户 {@code id}；每次鉴权按 id 查库加载角色/状态；禁用或软删拒绝。
 * 另有 private 测试构造器时，Spring 仍会看到「多构造器」；注入构造器必须标 {@link Autowired}。
 */
@Service
public class JwtServiceImpl implements JwtService {

    private final SecretKey signingKey;
    private final JwtParser jwtParser;
    private final AdminUserMapper adminUserMapper;
    private final PasswordVersionCache passwordVersionCache;

    @Autowired
    public JwtServiceImpl(JwtSigningKeyHolder signingKeyHolder, AdminUserMapper adminUserMapper) {
        this(signingKeyHolder.getSecretKey(), adminUserMapper, new PasswordVersionCache());
    }

    private JwtServiceImpl(
            SecretKey signingKey,
            AdminUserMapper adminUserMapper,
            PasswordVersionCache passwordVersionCache) {
        this.signingKey = signingKey;
        this.adminUserMapper = adminUserMapper;
        this.passwordVersionCache = passwordVersionCache;
        this.jwtParser = Jwts.parser()
                .verifyWith(signingKey)
                .build();
    }

    /** 测试与显式装配：直接使用给定 HMAC 密钥。 */
    public static JwtServiceImpl withKey(SecretKey signingKey, AdminUserMapper adminUserMapper) {
        return new JwtServiceImpl(signingKey, adminUserMapper, new PasswordVersionCache());
    }

    static JwtServiceImpl withKey(
            SecretKey signingKey,
            AdminUserMapper adminUserMapper,
            PasswordVersionCache passwordVersionCache) {
        return new JwtServiceImpl(signingKey, adminUserMapper, passwordVersionCache);
    }

    @Override
    public String issueToken(String userId, String passwordHash) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(AuthConstants.JWT_TTL_HOURS * 3600L);
        return Jwts.builder()
                .subject(userId)
                .claim(AuthConstants.JWT_CLAIM_PASSWORD_VERSION, PasswordVersion.of(passwordHash))
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(signingKey)
                .compact();
    }

    @Override
    public String requireSubject(String token) {
        return requirePrincipal(token).userId();
    }

    @Override
    public JwtPrincipal requirePrincipal(String token) {
        if (token == null || token.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
        try {
            Claims claims = jwtParser.parseSignedClaims(token).getPayload();
            String userId = claims.getSubject();
            if (userId == null || userId.isBlank()) {
                throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
            }
            Object versionClaim = claims.get(AuthConstants.JWT_CLAIM_PASSWORD_VERSION);
            if (!(versionClaim instanceof String presentedVersion) || presentedVersion.isBlank()) {
                throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
            }

            // 每次按 id 查库：角色/状态即时生效；密码版本缓存仅加速比对
            AdminUser loaded = adminUserMapper.selectById(userId);
            if (loaded == null || loaded.getDeletedAt() != null) {
                throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
            }
            if (!UserStatus.ACTIVE.getCode().equals(loaded.getStatus())) {
                throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
            }

            // 每次已查库：以库内哈希为准；缓存仅同步，避免改密后短暂不一致
            String dbVersion = PasswordVersion.of(loaded.getPasswordHash());
            passwordVersionCache.put(userId, dbVersion);
            if (!presentedVersion.equals(dbVersion)) {
                throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
            }

            CurrentUser currentUser = CurrentUser.from(loaded);
            return new JwtPrincipal(userId, loaded, currentUser);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new VastCortexException(VastCortexErrorCode.ADMIN_UNAUTHORIZED);
        }
    }

    @Override
    public void onPasswordChanged(String userId, String newPasswordHash) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        passwordVersionCache.put(userId, PasswordVersion.of(newPasswordHash));
    }
}
