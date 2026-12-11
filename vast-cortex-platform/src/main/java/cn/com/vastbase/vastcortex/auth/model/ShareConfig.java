package cn.com.vastbase.vastcortex.auth.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;

import java.util.ArrayList;
import java.util.List;

/**
 * 资源 share_config v2。本期仅允许 read_scope.access_level=global。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ShareConfig {

    public static final int VERSION = 2;
    public static final String ACCESS_GLOBAL = "global";
    public static final String ACCESS_USER = "user";
    public static final String ACCESS_DEPARTMENT = "department";

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

    private int version = VERSION;
    private Scope readScope = Scope.global();
    private Scope manageScope;

    public static ShareConfig defaultGlobal() {
        ShareConfig config = new ShareConfig();
        config.version = VERSION;
        config.readScope = Scope.global();
        config.manageScope = null;
        return config;
    }

    public static ShareConfig parseJson(String json) {
        if (json == null || json.isBlank()) {
            return defaultGlobal();
        }
        try {
            ShareConfig parsed = MAPPER.readValue(json, ShareConfig.class);
            if (parsed == null) {
                return defaultGlobal();
            }
            parsed.normalizeDefaults();
            return parsed;
        } catch (Exception ex) {
            throw new VastCortexBadRequestException("invalid share_config JSON");
        }
    }

    public String toJson() {
        try {
            return MAPPER.writeValueAsString(this);
        } catch (Exception ex) {
            throw new IllegalStateException("share_config serialize failed", ex);
        }
    }

    /**
     * 校验写入：本期拒绝 user / department access_level。
     */
    public void validateForWrite() {
        normalizeDefaults();
        rejectNonGlobal(readScope, "read_scope");
        if (manageScope != null) {
            rejectNonGlobal(manageScope, "manage_scope");
        }
    }

    private static void rejectNonGlobal(Scope scope, String field) {
        if (scope == null || scope.accessLevel == null || scope.accessLevel.isBlank()) {
            throw new VastCortexBadRequestException(field + ".access_level is required");
        }
        String level = scope.accessLevel.trim();
        if (ACCESS_USER.equals(level) || ACCESS_DEPARTMENT.equals(level)) {
            throw new VastCortexBadRequestException(
                    field + ".access_level=" + level + " is not allowed in this phase");
        }
        if (!ACCESS_GLOBAL.equals(level)) {
            throw new VastCortexBadRequestException(field + ".access_level must be global");
        }
    }

    private void normalizeDefaults() {
        if (version <= 0) {
            version = VERSION;
        }
        if (readScope == null) {
            readScope = Scope.global();
        }
        if (readScope.accessLevel == null || readScope.accessLevel.isBlank()) {
            readScope.accessLevel = ACCESS_GLOBAL;
        }
        if (readScope.departmentIds == null) {
            readScope.departmentIds = new ArrayList<>();
        }
        if (readScope.userIds == null) {
            readScope.userIds = new ArrayList<>();
        }
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public Scope getReadScope() {
        return readScope;
    }

    public void setReadScope(Scope readScope) {
        this.readScope = readScope;
    }

    public Scope getManageScope() {
        return manageScope;
    }

    public void setManageScope(Scope manageScope) {
        this.manageScope = manageScope;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Scope {

        private String accessLevel;
        private List<String> departmentIds = new ArrayList<>();
        private List<String> userIds = new ArrayList<>();

        public static Scope global() {
            Scope scope = new Scope();
            scope.accessLevel = ACCESS_GLOBAL;
            scope.departmentIds = new ArrayList<>();
            scope.userIds = new ArrayList<>();
            return scope;
        }

        public String getAccessLevel() {
            return accessLevel;
        }

        public void setAccessLevel(String accessLevel) {
            this.accessLevel = accessLevel;
        }

        public List<String> getDepartmentIds() {
            return departmentIds;
        }

        public void setDepartmentIds(List<String> departmentIds) {
            this.departmentIds = departmentIds;
        }

        public List<String> getUserIds() {
            return userIds;
        }

        public void setUserIds(List<String> userIds) {
            this.userIds = userIds;
        }
    }
}
