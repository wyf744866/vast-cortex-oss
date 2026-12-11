package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.ResourcePermissionLevel;
import cn.com.vastbase.vastcortex.auth.model.ShareConfig;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.auth.model.UserStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourcePermissionResolverTest {

    private final ResourcePermissionResolver resolver = new ResourcePermissionResolver();

    @Test
    void adminAndSuperadminManage() {
        assertEquals(
                ResourcePermissionLevel.MANAGE,
                resolver.resolve(user(UserRole.ADMIN), ShareConfig.defaultGlobal()));
        assertEquals(
                ResourcePermissionLevel.MANAGE,
                resolver.resolve(user(UserRole.SUPERADMIN), null));
        assertTrue(resolver.canManage(user(UserRole.ADMIN), null));
    }

    @Test
    void plainUserReadOnly() {
        CurrentUser u = user(UserRole.USER);
        assertEquals(ResourcePermissionLevel.READ, resolver.resolve(u, ShareConfig.defaultGlobal()));
        assertTrue(resolver.canRead(u, null));
        assertFalse(resolver.canManage(u, null));
    }

    private static CurrentUser user(UserRole role) {
        return new CurrentUser("u1", "u1", "U1", role, "default", UserStatus.ACTIVE);
    }
}
