package cn.com.vastbase.vastcortex.auth.model;

import cn.com.vastbase.vastcortex.auth.entity.AdminUser;

/**
 * 请求内当前控制台用户（鉴权后注入）。
 */
public final class CurrentUser {

    private final String id;
    private final String username;
    private final String displayName;
    private final UserRole role;
    private final String departmentId;
    private final UserStatus status;

    public CurrentUser(
            String id,
            String username,
            String displayName,
            UserRole role,
            String departmentId,
            UserStatus status) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.role = role;
        this.departmentId = departmentId;
        this.status = status;
    }

    public static CurrentUser from(AdminUser user) {
        if (user == null) {
            throw new IllegalArgumentException("user is required");
        }
        String display = user.getDisplayName();
        if (display == null || display.isBlank()) {
            display = user.getUsername();
        }
        return new CurrentUser(
                user.getId(),
                user.getUsername(),
                display,
                UserRole.fromCode(user.getRole()),
                user.getDepartmentId(),
                UserStatus.fromCode(user.getStatus()));
    }

    public String getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getDisplayName() {
        return displayName;
    }

    public UserRole getRole() {
        return role;
    }

    public String getDepartmentId() {
        return departmentId;
    }

    public UserStatus getStatus() {
        return status;
    }

    public boolean isAdminOrAbove() {
        return role.isAdminOrAbove();
    }

    public boolean isSuperadmin() {
        return role.isSuperadmin();
    }
}
