package cn.com.vastbase.vastcortex.interceptor;

import cn.com.vastbase.vastcortex.auth.model.UserRole;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * JWT 路径角色门禁。API Key（DualAuth）路径不校验本注解。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireRoles {

    UserRole[] value();
}
