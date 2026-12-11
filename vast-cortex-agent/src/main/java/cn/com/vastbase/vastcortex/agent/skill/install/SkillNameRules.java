package cn.com.vastbase.vastcortex.agent.skill.install;

import java.util.regex.Pattern;

/**
 * 本仓 Skill {@code name} 机器标识规则（对齐 Agent Skills：小写、数字、单短横线）。
 */
public final class SkillNameRules {

    public static final int MAX_NAME_LENGTH = 64;

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    private SkillNameRules() {
    }

    public static boolean isValid(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        if (name.length() > MAX_NAME_LENGTH) {
            return false;
        }
        return NAME_PATTERN.matcher(name).matches();
    }

    public static void requireValid(String name) {
        if (!isValid(name)) {
            throw new IllegalArgumentException(
                    "skill name must be lowercase letters/digits with single hyphens, max "
                            + MAX_NAME_LENGTH + " chars");
        }
    }
}
