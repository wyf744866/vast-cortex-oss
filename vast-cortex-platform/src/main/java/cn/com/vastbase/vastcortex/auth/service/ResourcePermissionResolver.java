package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.ResourcePermissionLevel;
import cn.com.vastbase.vastcortex.auth.model.ShareConfig;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import org.springframework.stereotype.Component;

/**
 * 本期：列表不过滤；admin+/SA → manage，其余登录 → read。share_config 列占位。
 */
@Component
public class ResourcePermissionResolver {

    public ResourcePermissionLevel resolve(CurrentUser user, ShareConfig shareConfig) {
        if (user == null) {
            throw new IllegalArgumentException("user is required");
        }
        // shareConfig 本期不参与列表过滤；写入侧单独 validateForWrite
        UserRole role = user.getRole();
        if (role == UserRole.SUPERADMIN || role == UserRole.ADMIN) {
            return ResourcePermissionLevel.MANAGE;
        }
        return ResourcePermissionLevel.READ;
    }

    public boolean canManage(CurrentUser user, ShareConfig shareConfig) {
        return resolve(user, shareConfig) == ResourcePermissionLevel.MANAGE;
    }

    public boolean canRead(CurrentUser user, ShareConfig shareConfig) {
        ResourcePermissionLevel level = resolve(user, shareConfig);
        return level == ResourcePermissionLevel.READ || level == ResourcePermissionLevel.MANAGE;
    }
}
