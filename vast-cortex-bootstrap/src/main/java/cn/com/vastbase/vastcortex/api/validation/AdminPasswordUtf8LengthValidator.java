package cn.com.vastbase.vastcortex.api.validation;

import cn.com.vastbase.vastcortex.auth.support.AdminPasswordRules;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * {@link AdminPasswordUtf8Length}：委托 {@link AdminPasswordRules}。
 * {@code null} 交由 {@code @NotBlank} 处理。
 */
public class AdminPasswordUtf8LengthValidator implements ConstraintValidator<AdminPasswordUtf8Length, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        return AdminPasswordRules.isUtf8ByteLengthValid(value);
    }
}
