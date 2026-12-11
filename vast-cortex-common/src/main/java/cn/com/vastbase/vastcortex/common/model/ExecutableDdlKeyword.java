package cn.com.vastbase.vastcortex.common.model;

import java.util.Locale;

/**
 * 可执行 DDL 起始关键字枚举（迁移改写场景常见）。
 * <p>
 * 取值即 SQL 语句首词（全大写），匹配时不区分大小写、整词比较。
 * 消费方：{@code EffectiveDdl#hasExecutableSql} 白名单判定、prompt / openspec 的关键字列举。
 */
public enum ExecutableDdlKeyword {

    /** 建对象：表 / 索引 / 视图 / 序列 / 函数等。 */
    CREATE("CREATE"),

    /** 改对象：加列 / 加约束 / 改存储参数等。 */
    ALTER("ALTER"),

    /** 删对象。 */
    DROP("DROP"),

    /** 注释对象 / 列（COMMENT ON ...）。 */
    COMMENT("COMMENT"),

    /** 授权。 */
    GRANT("GRANT"),

    /** 回收权限。 */
    REVOKE("REVOKE"),

    /** 清空表数据。 */
    TRUNCATE("TRUNCATE"),

    /** 重命名对象。 */
    RENAME("RENAME"),

    /** CREATE OR REPLACE 路径的独立首词（如 REPLACE VIEW ...，方言差异兜底）。 */
    REPLACE("REPLACE"),

    /** PostgreSQL / 兼容库匿名块（DO $$ ... $$）。 */
    DO("DO");

    private final String value;

    ExecutableDdlKeyword(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    /**
     * 判断语句首词是否命中白名单，不区分大小写。
     */
    public static boolean matches(String word) {
        if (word == null || word.isEmpty()) {
            return false;
        }
        String upper = word.toUpperCase(Locale.ROOT);
        for (ExecutableDdlKeyword keyword : values()) {
            if (keyword.value.equals(upper)) {
                return true;
            }
        }
        return false;
    }
}
