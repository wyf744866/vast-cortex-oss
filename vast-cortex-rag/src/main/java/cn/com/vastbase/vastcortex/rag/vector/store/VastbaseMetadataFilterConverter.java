package cn.com.vastbase.vastcortex.rag.vector.store;

import cn.com.vastbase.vastcortex.common.exception.VastCortexRagException;
import org.springframework.ai.vectorstore.filter.Filter;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 将 Spring AI {@link Filter.Expression} 转为 Vastbase 可用的 {@code metadata->>'key' = ?} 谓词。
 * <p>
 * 目标库无 {@code jsonb @@ jsonpath}，不得复用 {@code PgVectorFilterExpressionConverter} 的包装路径。
 * 第一版仅支持 {@link Filter.ExpressionType#EQ} 与 {@link Filter.ExpressionType#AND}
 * （线上 {@code source_db} / {@code target_version}）。
 */
public final class VastbaseMetadataFilterConverter {

    /** Filter.Key 仅允许业务侧结构化字段名，禁止拼进 SQL 的异常字符。 */
    private static final Pattern METADATA_KEY_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private VastbaseMetadataFilterConverter() {
    }

    /**
     * @return SQL 片段（可空）与按出现顺序排列的绑定参数；无过滤时 sql 为空串、params 空列表
     */
    public static ConvertedFilter convert(Filter.Expression expression) {
        if (expression == null) {
            return ConvertedFilter.none();
        }
        StringBuilder sql = new StringBuilder();
        List<Object> params = new ArrayList<>();
        appendExpression(expression, sql, params);
        return new ConvertedFilter(sql.toString(), List.copyOf(params));
    }

    private static void appendExpression(Filter.Operand operand, StringBuilder sql, List<Object> params) {
        if (operand instanceof Filter.Group group) {
            sql.append('(');
            appendExpression(group.content(), sql, params);
            sql.append(')');
            return;
        }
        if (!(operand instanceof Filter.Expression expression)) {
            throw new VastCortexRagException(
                    "vastbase metadata filter unsupported operand: "
                            + (operand == null ? "null" : operand.getClass().getSimpleName()));
        }
        Filter.ExpressionType type = expression.type();
        if (type == Filter.ExpressionType.AND) {
            appendExpression(expression.left(), sql, params);
            sql.append(" AND ");
            appendExpression(expression.right(), sql, params);
            return;
        }
        if (type == Filter.ExpressionType.EQ) {
            appendEq(expression, sql, params);
            return;
        }
        throw new VastCortexRagException(
                "vastbase metadata filter unsupported expression type: " + type
                        + " (first version supports EQ and AND only)");
    }

    private static void appendEq(Filter.Expression expression, StringBuilder sql, List<Object> params) {
        if (!(expression.left() instanceof Filter.Key key)) {
            throw new VastCortexRagException("vastbase EQ filter left operand must be a Key");
        }
        if (!(expression.right() instanceof Filter.Value value)) {
            throw new VastCortexRagException("vastbase EQ filter right operand must be a Value");
        }
        Object raw = value.value();
        if (raw == null) {
            throw new VastCortexRagException("vastbase EQ filter value must not be null");
        }
        String keyName = key.key();
        if (keyName == null || !METADATA_KEY_PATTERN.matcher(keyName).matches()) {
            throw new VastCortexRagException("vastbase EQ filter key illegal: " + keyName);
        }
        sql.append("metadata->>'").append(keyName).append("' = ?");
        params.add(String.valueOf(raw));
    }

    /**
     * @param sqlFragment 不含前导 AND 的 WHERE 片段；无过滤时为空
     * @param params      与 {@code ?} 一一对应
     */
    public record ConvertedFilter(String sqlFragment, List<Object> params) {
        public static ConvertedFilter none() {
            return new ConvertedFilter("", List.of());
        }

        public boolean isEmpty() {
            return sqlFragment.isEmpty();
        }
    }
}
