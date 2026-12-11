package cn.com.vastbase.vastcortex.auth.service.impl;

import cn.com.vastbase.vastcortex.auth.AdminAuthH2Support;
import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.mapper.AdminUserMapper;
import cn.com.vastbase.vastcortex.auth.mapper.DepartmentMapper;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.MybatisH2Support;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminUserAdminServiceImplTest {

    private static final String JWT_SECRET = "vast-cortex-test-jwt-secret-key-32b";

    private AdminUserAdminServiceImpl service;
    private AdminUserMapper userMapper;

    @BeforeEach
    void setUp() {
        DataSource ds = AdminAuthH2Support.newDataSource();
        AdminAuthH2Support.createAdminUserTable(ds);
        AdminAuthH2Support.insertAdmin(ds, AuthConstants.SEEDED_DEFAULT_ADMIN_PASSWORD_HASH);
        userMapper = MybatisH2Support.mapper(ds, AdminUserMapper.class);
        DepartmentMapper departmentMapper = MybatisH2Support.mapper(ds, DepartmentMapper.class);
        SecretKey key = Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8));
        JwtService jwtService = JwtServiceImpl.withKey(key, userMapper);
        service = new AdminUserAdminServiceImpl(userMapper, departmentMapper, jwtService);
    }

    @Test
    void cannotDeleteLastSuperadmin() {
        CurrentUser actor = CurrentUser.from(userMapper.selectById("admin"));
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> service.softDelete(actor, "admin"));
        assertTrue(ex.getMessage().contains("yourself") || ex.getMessage().contains("superadmin"));
    }

    @Test
    void cannotDemoteLastSuperadmin() {
        CurrentUser actor = CurrentUser.from(userMapper.selectById("admin"));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.update(actor, "admin", null, UserRole.ADMIN.getCode(), null));
    }

    @Test
    void adminCreatesUserWithIdEqualsUsername() {
        CurrentUser actor = CurrentUser.from(userMapper.selectById("admin"));
        var created = service.create(actor, "carol", "Carol", UserRole.USER.getCode(), "password1");
        assertTrue("carol".equals(created.id()));
        assertTrue("carol".equals(created.username()));
        AdminUser row = userMapper.selectById("carol");
        assertTrue(row != null);
        assertTrue(UserStatus.ACTIVE.getCode().equals(row.getStatus()));
    }
}
