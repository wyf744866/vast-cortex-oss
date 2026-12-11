package cn.com.vastbase.vastcortex.auth.model;

/**
 * 控制台用户角色（与 vc_admin_user.role 一致）。
 */
public enum UserRole {

    USER("user"),
    ADMIN("admin"),
    SUPERADMIN("superadmin");

    private final String code;

    UserRole(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public boolean isAdminOrAbove() {
        return this == ADMIN || this == SUPERADMIN;
    }

    public boolean isSuperadmin() {
        return this == SUPERADMIN;
    }

    public static UserRole fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("role is required");
        }
        String trimmed = code.trim();
        for (UserRole role : values()) {
            if (role.code.equals(trimmed)) {
                return role;
            }
        }
        throw new IllegalArgumentException("unknown role: " + code);
    }
}
