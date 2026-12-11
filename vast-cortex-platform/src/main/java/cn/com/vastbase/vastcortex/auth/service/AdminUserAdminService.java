package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.model.CurrentUser;

import java.time.Instant;
import java.util.List;

/**
 * 控制台用户管理（admin+）。
 */
public interface AdminUserAdminService {

    record UserSummary(
            String id,
            String username,
            String displayName,
            String role,
            String status,
            String departmentId,
            String departmentName,
            Instant lastLoginAt) {
    }

    record PageResult(List<UserSummary> items, long total) {
    }

    PageResult list(CurrentUser actor, int page, int size);

    UserSummary create(
            CurrentUser actor,
            String username,
            String displayName,
            String role,
            String initialPassword);

    UserSummary update(
            CurrentUser actor,
            String id,
            String displayName,
            String role,
            String status);

    void softDelete(CurrentUser actor, String id);

    void resetPassword(CurrentUser actor, String id, String newPassword);
}
