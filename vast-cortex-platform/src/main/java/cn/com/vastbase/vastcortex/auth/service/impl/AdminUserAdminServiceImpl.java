package cn.com.vastbase.vastcortex.auth.service.impl;

import cn.com.vastbase.vastcortex.auth.entity.AdminUser;
import cn.com.vastbase.vastcortex.auth.entity.Department;
import cn.com.vastbase.vastcortex.auth.mapper.AdminUserMapper;
import cn.com.vastbase.vastcortex.auth.mapper.DepartmentMapper;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import cn.com.vastbase.vastcortex.auth.service.AdminUserAdminService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.auth.support.AdminPasswordRules;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link AdminUserAdminService} 默认实现。
 */
@Service
public class AdminUserAdminServiceImpl implements AdminUserAdminService {

    private static final int DEFAULT_PAGE = 1;
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final String DELETED_USERNAME_PREFIX = "deleted__";
    private static final String MSG_LAST_SUPERADMIN = "cannot remove or demote the last superadmin";
    private static final String MSG_SELF_DELETE = "cannot delete yourself";
    private static final String MSG_ADMIN_SCOPE = "admin may only manage role=user members";
    private static final String MSG_PROMOTE_DENIED = "only superadmin may assign admin or superadmin";

    private final AdminUserMapper adminUserMapper;
    private final DepartmentMapper departmentMapper;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;

    public AdminUserAdminServiceImpl(
            AdminUserMapper adminUserMapper,
            DepartmentMapper departmentMapper,
            JwtService jwtService) {
        this.adminUserMapper = adminUserMapper;
        this.departmentMapper = departmentMapper;
        this.jwtService = jwtService;
        this.passwordEncoder = new BCryptPasswordEncoder();
    }

    @Override
    public PageResult list(CurrentUser actor, int page, int size) {
        requireAdminOrAbove(actor);
        int p = page < 1 ? DEFAULT_PAGE : page;
        int s = size < 1 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        Long total = adminUserMapper.selectCount(Wrappers.<AdminUser>lambdaQuery()
                .isNull(AdminUser::getDeletedAt));
        long totalCount = total == null ? 0L : total;
        if (totalCount == 0L) {
            return new PageResult(List.of(), 0L);
        }
        long offset = (long) (p - 1) * s;
        List<AdminUser> rows = adminUserMapper.selectList(Wrappers.<AdminUser>lambdaQuery()
                .isNull(AdminUser::getDeletedAt)
                .orderByAsc(AdminUser::getUsername)
                .last("LIMIT " + s + " OFFSET " + offset));
        List<UserSummary> items = new ArrayList<>(rows.size());
        for (AdminUser row : rows) {
            items.add(toSummary(row));
        }
        return new PageResult(items, totalCount);
    }

    @Override
    @Transactional
    public UserSummary create(
            CurrentUser actor,
            String username,
            String displayName,
            String role,
            String initialPassword) {
        requireAdminOrAbove(actor);
        String trimmedUsername = requireUsername(username);
        UserRole targetRole = parseAssignableRole(actor, role);
        if (!AdminPasswordRules.isUtf8ByteLengthValid(initialPassword)) {
            throw new VastCortexBadRequestException(AdminPasswordRules.MESSAGE_LENGTH_INVALID);
        }
        AdminUser existing = adminUserMapper.selectById(trimmedUsername);
        if (existing != null) {
            throw new VastCortexConflictException("user id already exists: " + trimmedUsername);
        }
        Long usernameTaken = adminUserMapper.selectCount(Wrappers.<AdminUser>lambdaQuery()
                .eq(AdminUser::getUsername, trimmedUsername)
                .isNull(AdminUser::getDeletedAt));
        if (usernameTaken != null && usernameTaken > 0) {
            throw new VastCortexConflictException("username already exists: " + trimmedUsername);
        }

        AdminUser row = new AdminUser();
        row.setId(trimmedUsername);
        row.setUsername(trimmedUsername);
        row.setPasswordHash(passwordEncoder.encode(initialPassword));
        row.setRole(targetRole.getCode());
        row.setDepartmentId(Department.DEFAULT_DEPARTMENT_ID);
        row.setDisplayName(blankToNull(displayName));
        row.setStatus(UserStatus.ACTIVE.getCode());
        row.setCreatedAt(Instant.now());
        adminUserMapper.insert(row);
        return toSummary(row);
    }

    @Override
    @Transactional
    public UserSummary update(
            CurrentUser actor,
            String id,
            String displayName,
            String role,
            String status) {
        requireAdminOrAbove(actor);
        AdminUser target = requireActiveUser(id);
        assertCanManageTarget(actor, target);

        if (displayName != null) {
            target.setDisplayName(blankToNull(displayName));
        }
        if (role != null && !role.isBlank()) {
            UserRole newRole = parseAssignableRole(actor, role);
            if (isLastSuperadmin(target) && newRole != UserRole.SUPERADMIN) {
                throw new VastCortexBadRequestException(MSG_LAST_SUPERADMIN);
            }
            target.setRole(newRole.getCode());
        }
        if (status != null && !status.isBlank()) {
            UserStatus newStatus = UserStatus.fromCode(status);
            if (isLastSuperadmin(target) && newStatus == UserStatus.DISABLED) {
                throw new VastCortexBadRequestException(MSG_LAST_SUPERADMIN);
            }
            target.setStatus(newStatus.getCode());
        }
        adminUserMapper.updateById(target);
        return toSummary(adminUserMapper.selectById(target.getId()));
    }

    @Override
    @Transactional
    public void softDelete(CurrentUser actor, String id) {
        requireAdminOrAbove(actor);
        AdminUser target = requireActiveUser(id);
        if (actor.getId().equals(target.getId())) {
            throw new VastCortexBadRequestException(MSG_SELF_DELETE);
        }
        assertCanManageTarget(actor, target);
        if (isLastSuperadmin(target)) {
            throw new VastCortexBadRequestException(MSG_LAST_SUPERADMIN);
        }
        String freedUsername = DELETED_USERNAME_PREFIX + target.getId();
        adminUserMapper.update(null, Wrappers.<AdminUser>lambdaUpdate()
                .set(AdminUser::getUsername, freedUsername)
                .set(AdminUser::getStatus, UserStatus.DISABLED.getCode())
                .set(AdminUser::getDeletedAt, Instant.now())
                .eq(AdminUser::getId, target.getId())
                .isNull(AdminUser::getDeletedAt));
    }

    @Override
    @Transactional
    public void resetPassword(CurrentUser actor, String id, String newPassword) {
        requireAdminOrAbove(actor);
        if (!AdminPasswordRules.isUtf8ByteLengthValid(newPassword)) {
            throw new VastCortexBadRequestException(AdminPasswordRules.MESSAGE_LENGTH_INVALID);
        }
        AdminUser target = requireActiveUser(id);
        if (actor.getId().equals(target.getId())) {
            throw new VastCortexBadRequestException("use /admin/me/password to change your own password");
        }
        assertCanResetPassword(actor, target);
        String newHash = passwordEncoder.encode(newPassword);
        adminUserMapper.update(null, Wrappers.<AdminUser>lambdaUpdate()
                .set(AdminUser::getPasswordHash, newHash)
                .eq(AdminUser::getId, target.getId()));
        jwtService.onPasswordChanged(target.getId(), newHash);
    }

    private void assertCanResetPassword(CurrentUser actor, AdminUser target) {
        UserRole targetRole = UserRole.fromCode(target.getRole());
        if (actor.isSuperadmin()) {
            return;
        }
        // admin 仅可重置 user
        if (targetRole != UserRole.USER) {
            throw new VastCortexException(VastCortexErrorCode.FORBIDDEN);
        }
    }

    private void assertCanManageTarget(CurrentUser actor, AdminUser target) {
        UserRole targetRole = UserRole.fromCode(target.getRole());
        if (actor.isSuperadmin()) {
            return;
        }
        if (targetRole != UserRole.USER) {
            throw new VastCortexBadRequestException(MSG_ADMIN_SCOPE);
        }
    }

    private UserRole parseAssignableRole(CurrentUser actor, String role) {
        UserRole parsed = UserRole.fromCode(role);
        if (parsed == UserRole.USER) {
            return parsed;
        }
        if (!actor.isSuperadmin()) {
            throw new VastCortexBadRequestException(MSG_PROMOTE_DENIED);
        }
        return parsed;
    }

    private boolean isLastSuperadmin(AdminUser target) {
        if (!UserRole.SUPERADMIN.getCode().equals(target.getRole())) {
            return false;
        }
        Long count = adminUserMapper.selectCount(Wrappers.<AdminUser>lambdaQuery()
                .eq(AdminUser::getRole, UserRole.SUPERADMIN.getCode())
                .eq(AdminUser::getStatus, UserStatus.ACTIVE.getCode())
                .isNull(AdminUser::getDeletedAt));
        return count != null && count <= 1L;
    }

    private AdminUser requireActiveUser(String id) {
        if (id == null || id.isBlank()) {
            throw new VastCortexBadRequestException("user id is required");
        }
        AdminUser user = adminUserMapper.selectById(id.trim());
        if (user == null || user.getDeletedAt() != null) {
            throw new VastCortexNotFoundException("user not found");
        }
        return user;
    }

    private UserSummary toSummary(AdminUser user) {
        String deptName = Department.DEFAULT_DEPARTMENT_ID;
        if (user.getDepartmentId() != null) {
            Department dept = departmentMapper.selectById(user.getDepartmentId());
            if (dept != null && dept.getName() != null && !dept.getName().isBlank()) {
                deptName = dept.getName();
            }
        }
        String display = user.getDisplayName();
        if (display == null || display.isBlank()) {
            display = user.getUsername();
        }
        return new UserSummary(
                user.getId(),
                user.getUsername(),
                display,
                user.getRole(),
                user.getStatus(),
                user.getDepartmentId(),
                deptName,
                user.getLastLoginAt());
    }

    private static void requireAdminOrAbove(CurrentUser actor) {
        if (actor == null || !actor.isAdminOrAbove()) {
            throw new VastCortexException(VastCortexErrorCode.FORBIDDEN);
        }
    }

    private static String requireUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new VastCortexBadRequestException("username is required");
        }
        String trimmed = username.trim();
        if (trimmed.length() > 64) {
            throw new VastCortexBadRequestException("username too long");
        }
        if (trimmed.startsWith(DELETED_USERNAME_PREFIX)) {
            throw new VastCortexBadRequestException("username reserved");
        }
        return trimmed;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
