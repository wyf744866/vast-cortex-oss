package cn.com.vastbase.vastcortex.api.validation;

import cn.com.vastbase.vastcortex.auth.support.AdminPasswordRules;
import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 按 UTF-8 字节数限制管理员密码，与 {@link AdminPasswordRules} 对齐（避免 {@code @Size} 的字符语义）。
 */
@Documented
@Constraint(validatedBy = AdminPasswordUtf8LengthValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface AdminPasswordUtf8Length {

    String message() default AdminPasswordRules.MESSAGE_LENGTH_INVALID;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
