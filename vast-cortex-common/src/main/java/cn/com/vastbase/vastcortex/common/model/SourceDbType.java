package cn.com.vastbase.vastcortex.common.model;

import java.util.Locale;

/**
 * 源数据库类型。取值与 API / 任务表 / {@code dialectrules/channel/} 文件名一致。
 * <p>
 * {@link #ALL} 仅作对象规则回退文件名（{@code <对象类型>/all.md}），不是可请求的源库通道。
 */
public enum SourceDbType {

    ORACLE("oracle"),
    MYSQL("mysql"),
    SQLSERVER("sqlserver"),
    POSTGRESQL("postgresql"),
    VASTBASE("vastbase"),

    /** 对象规则通用回退，对应 {@code dialectrules/<对象类型>/all.md}。 */
    ALL("all");

    private final String value;

    SourceDbType(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    /** 是否可作为源库通道加载 {@code channel/<value>.md}。 */
    public boolean isChannel() {
        return this != ALL;
    }

    /**
     * 将字符串解析为枚举，不区分大小写、首尾空白忽略；无法识别时返回 {@code null}。
     */
    public static SourceDbType fromValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        SourceDbType alias = fromAlias(normalized);
        if (alias != null) {
            return alias;
        }
        for (SourceDbType type : values()) {
            if (type.value.equals(normalized)) {
                return type;
            }
        }
        return null;
    }

    /**
     * 识别成功返回规范 value；无法识别时返回原字符串（仅 trim）；
     * {@code null}/空白返回空串。
     */
    public static String resolveValue(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String trimmed = value.trim();
        SourceDbType type = fromValue(trimmed);
        if (type != null) {
            return type.getValue();
        }
        return trimmed;
    }

    /**
     * 归一化为小写通道 value；已知别名（如 mssql、pg）映射为规范值；
     * 无法识别时返回 trim 后小写原串。
     */
    public static String normalizeValue(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        SourceDbType type = fromValue(value);
        if (type != null) {
            return type.getValue();
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 从 convert-rule 文件名推断源库通道（如 {@code Oracle到Vastbase...} → oracle）。
     */
    public static String inferFromFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "";
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.startsWith(MYSQL.getValue())) {
            return MYSQL.getValue();
        }
        if (lower.startsWith(ORACLE.getValue())) {
            return ORACLE.getValue();
        }
        if (lower.startsWith(POSTGRESQL.getValue()) || lower.startsWith("postgres")) {
            return POSTGRESQL.getValue();
        }
        if (lower.startsWith("sql server") || lower.startsWith(SQLSERVER.getValue())) {
            return SQLSERVER.getValue();
        }
        return "";
    }

    private static SourceDbType fromAlias(String normalized) {
        if (normalized.equals("postgres") || normalized.equals("pg")) {
            return POSTGRESQL;
        }
        if (normalized.equals("sql server") || normalized.equals("mssql")) {
            return SQLSERVER;
        }
        return null;
    }
}
