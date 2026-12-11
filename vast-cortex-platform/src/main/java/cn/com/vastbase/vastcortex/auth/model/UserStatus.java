package cn.com.vastbase.vastcortex.auth.model;

/**
 * 控制台用户状态（与 vc_admin_user.status 一致）。
 */
public enum UserStatus {

    ACTIVE("active"),
    DISABLED("disabled");

    private final String code;

    UserStatus(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static UserStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("status is required");
        }
        String trimmed = code.trim();
        for (UserStatus status : values()) {
            if (status.code.equals(trimmed)) {
                return status;
            }
        }
        throw new IllegalArgumentException("unknown status: " + code);
    }
}
