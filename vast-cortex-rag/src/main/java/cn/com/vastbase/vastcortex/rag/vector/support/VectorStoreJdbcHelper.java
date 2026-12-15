package cn.com.vastbase.vastcortex.rag.vector.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.List;

/**
 * 向量物理表级薄 JDBC 工具：catalog 探针、DDL、代际 DELETE。
 * 方法按 schema / 表名 / 索引名（或 FQN）参数化，不理解 {@link cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey}，
 * 也不封装换维 promote 整段编排。
 * <p>
 * <b>两后端共享列契约</b>（pgvector / vastbase 建表必须对齐，否则静默失效）：
 * embedding 列名 {@code embedding}（typmod 存维度）、metadata 列名 {@code metadata}（JSON，支持 {@code ->>}）、
 * 代际键 {@code rebuild_id}。
 */
@Component
public class VectorStoreJdbcHelper {

    private static final Logger log = LoggerFactory.getLogger(VectorStoreJdbcHelper.class);

    private static final String EMBEDDING_COLUMN = "embedding";
    private static final String SQL_DROP_TABLE_IF_EXISTS = "DROP TABLE IF EXISTS ";
    /** 与 Lifecycle / ManagedCorpusIndexer 写入 metadata 的代际键一致。 */
    private static final String REBUILD_ID_META = "rebuild_id";

    /** MANAGED 单文件入库写入 metadata 的文件标识键。 */
    private static final String FILE_ID_META = "file_id";

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    @Autowired
    public VectorStoreJdbcHelper(DataSource dataSource) {
        this(dataSource, new JdbcTemplate(dataSource));
    }

    /** 测试可注入 mock {@link JdbcTemplate}。 */
    VectorStoreJdbcHelper(DataSource dataSource, JdbcTemplate jdbc) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
    }

    public DataSource dataSource() {
        return dataSource;
    }

    public JdbcTemplate jdbcTemplate() {
        return jdbc;
    }

    public boolean tableExists(String schema, String table) {
        try {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM pg_class c "
                            + "JOIN pg_namespace n ON c.relnamespace = n.oid "
                            + "WHERE n.nspname = ? AND c.relname = ? AND c.relkind = 'r'",
                    Integer.class,
                    schema,
                    table);
            return count != null && count > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public boolean indexExists(String schema, String index) {
        try {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM pg_class c "
                            + "JOIN pg_namespace n ON c.relnamespace = n.oid "
                            + "WHERE n.nspname = ? AND c.relname = ? AND c.relkind = 'i'",
                    Integer.class,
                    schema,
                    index);
            return count != null && count > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 读指定表 embedding 列的 pgvector typmod；表或列不存在返回 null。
     */
    public Integer readEmbeddingColumnDimensions(String schema, String table) {
        try {
            List<Integer> rows = jdbc.query(
                    "SELECT a.atttypmod FROM pg_attribute a "
                            + "JOIN pg_class c ON a.attrelid = c.oid "
                            + "JOIN pg_namespace n ON c.relnamespace = n.oid "
                            + "WHERE n.nspname = ? AND c.relname = ? AND a.attname = ? AND NOT a.attisdropped",
                    (rs, rowNum) -> {
                        int typmod = rs.getInt(1);
                        if (rs.wasNull() || typmod <= 0) {
                            return null;
                        }
                        return typmod;
                    },
                    schema,
                    table,
                    EMBEDDING_COLUMN);
            if (rows.isEmpty()) {
                return null;
            }
            return rows.get(0);
        } catch (RuntimeException e) {
            log.warn("failed to read embedding column dimensions on {}.{}: {}",
                    schema, table, e.getMessage());
            return null;
        }
    }

    /** 软失败：orphan / abandon 等事务外路径。事务内不能靠这里吞异常后继续。 */
    public void dropTableIfExists(String fqn) {
        try {
            dropTableIfExistsOrThrow(fqn);
        } catch (RuntimeException e) {
            log.warn("failed to drop {}: {}", fqn, e.getMessage());
        }
    }

    /** 不吞异常；promote 事务内预清残留 bak 用这条。 */
    public void dropTableIfExistsOrThrow(String fqn) {
        jdbc.execute(SQL_DROP_TABLE_IF_EXISTS + fqn);
    }

    /** 硬失败：promote 事务内使用。 */
    public void dropTable(String fqn) {
        jdbc.execute("DROP TABLE " + fqn);
    }

    /** 硬失败：仅改表名（同 schema）。 */
    public void renameTable(String schema, String from, String to) {
        jdbc.execute("ALTER TABLE " + schema + "." + from + " RENAME TO " + to);
    }

    /** 硬失败：仅改索引名（同 schema）。 */
    public void renameIndex(String schema, String from, String to) {
        jdbc.execute("ALTER INDEX " + schema + "." + from + " RENAME TO " + to);
    }

    /**
     * 删除非 keepRebuildId 的行（含无 rebuild_id 的历史行）。返回删除行数。
     */
    public int deleteOtherGenerations(String fqn, String keepRebuildId) {
        return jdbc.update(
                "DELETE FROM " + fqn
                        + " WHERE (metadata->>'" + REBUILD_ID_META + "') IS DISTINCT FROM ?",
                keepRebuildId);
    }

    /** 删除指定 rebuild_id 的半成品行。返回删除行数。 */
    public int deleteRebuildGeneration(String fqn, String rebuildId) {
        return jdbc.update(
                "DELETE FROM " + fqn
                        + " WHERE metadata->>'" + REBUILD_ID_META + "' = ?",
                rebuildId);
    }

    /**
     * 删除某文件非 keepRebuildId 的行（含无 rebuild_id 的历史行）。返回删除行数。
     */
    public int deleteFileOtherGenerations(String fqn, String fileId, String keepRebuildId) {
        return jdbc.update(
                "DELETE FROM " + fqn
                        + " WHERE metadata->>'" + FILE_ID_META + "' = ?"
                        + " AND (metadata->>'" + REBUILD_ID_META + "') IS DISTINCT FROM ?",
                fileId,
                keepRebuildId);
    }

    /** 删除某文件指定 rebuild_id 的半成品行。返回删除行数。 */
    public int deleteFileGeneration(String fqn, String fileId, String rebuildId) {
        return jdbc.update(
                "DELETE FROM " + fqn
                        + " WHERE metadata->>'" + FILE_ID_META + "' = ?"
                        + " AND metadata->>'" + REBUILD_ID_META + "' = ?",
                fileId,
                rebuildId);
    }

    /** 删除某文件的全部向量行。返回删除行数。 */
    public int deleteByFile(String fqn, String fileId) {
        return jdbc.update(
                "DELETE FROM " + fqn
                        + " WHERE metadata->>'" + FILE_ID_META + "' = ?",
                fileId);
    }
}
