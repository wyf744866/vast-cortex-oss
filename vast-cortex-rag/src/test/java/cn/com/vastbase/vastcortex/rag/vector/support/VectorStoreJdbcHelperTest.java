package cn.com.vastbase.vastcortex.rag.vector.support;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link VectorStoreJdbcHelper} 单测：mock {@link JdbcTemplate} 校验 SQL 形态与软/硬失败语义。
 */
class VectorStoreJdbcHelperTest {

    private static final String SCHEMA = "public";
    private static final String TABLE = "rag_vector_store_rule";
    private static final String FQN = SCHEMA + "." + TABLE;

    private JdbcTemplate jdbc;
    private VectorStoreJdbcHelper helper;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        helper = new VectorStoreJdbcHelper(mock(DataSource.class), jdbc);
    }

    @Test
    void tableExistsTrueWhenCountPositive() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(SCHEMA), eq(TABLE)))
                .thenReturn(1);
        assertTrue(helper.tableExists(SCHEMA, TABLE));
    }

    @Test
    void tableExistsFalseOnException() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(SCHEMA), eq(TABLE)))
                .thenThrow(new RuntimeException("boom"));
        assertFalse(helper.tableExists(SCHEMA, TABLE));
    }

    @Test
    void indexExistsTrueWhenCountPositive() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(SCHEMA), eq("rag_vector_store_rule_index")))
                .thenReturn(1);
        assertTrue(helper.indexExists(SCHEMA, "rag_vector_store_rule_index"));
    }

    @Test
    void readEmbeddingColumnDimensionsReturnsTypmod() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(SCHEMA), eq(TABLE), eq("embedding")))
                .thenReturn(List.of(8));
        assertEquals(8, helper.readEmbeddingColumnDimensions(SCHEMA, TABLE));
    }

    @Test
    void readEmbeddingColumnDimensionsNullWhenEmpty() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(SCHEMA), eq(TABLE), eq("embedding")))
                .thenReturn(List.of());
        assertNull(helper.readEmbeddingColumnDimensions(SCHEMA, TABLE));
    }

    @Test
    void dropTableIfExistsSoftFails() {
        doThrow(new RuntimeException("drop failed"))
                .when(jdbc).execute(anyString());
        helper.dropTableIfExists(FQN);
        verify(jdbc).execute("DROP TABLE IF EXISTS " + FQN);
    }

    @Test
    void dropTableIfExistsOrThrowPropagates() {
        doThrow(new RuntimeException("drop failed"))
                .when(jdbc).execute(anyString());
        try {
            helper.dropTableIfExistsOrThrow(FQN);
        } catch (RuntimeException e) {
            assertEquals("drop failed", e.getMessage());
        }
        verify(jdbc).execute("DROP TABLE IF EXISTS " + FQN);
    }

    @Test
    void dropTableHardPropagates() {
        doThrow(new RuntimeException("missing"))
                .when(jdbc).execute("DROP TABLE " + FQN);
        try {
            helper.dropTable(FQN);
        } catch (RuntimeException e) {
            assertEquals("missing", e.getMessage());
        }
        verify(jdbc).execute("DROP TABLE " + FQN);
    }

    @Test
    void renameTableAndIndexUseHardDdl() {
        helper.renameTable(SCHEMA, "from_t", "to_t");
        helper.renameIndex(SCHEMA, "from_i", "to_i");
        verify(jdbc).execute("ALTER TABLE " + SCHEMA + ".from_t RENAME TO to_t");
        verify(jdbc).execute("ALTER INDEX " + SCHEMA + ".from_i RENAME TO to_i");
    }

    @Test
    void deleteOtherGenerationsUsesRebuildIdDistinctFrom() {
        when(jdbc.update(anyString(), eq("keep-gen"))).thenReturn(3);
        assertEquals(3, helper.deleteOtherGenerations(FQN, "keep-gen"));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(), eq("keep-gen"));
        assertTrue(sql.getValue().contains("IS DISTINCT FROM"));
        assertTrue(sql.getValue().contains("rebuild_id"));
    }

    @Test
    void deleteRebuildGenerationUsesEquality() {
        when(jdbc.update(anyString(), eq("fail-gen"))).thenReturn(2);
        assertEquals(2, helper.deleteRebuildGeneration(FQN, "fail-gen"));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(), eq("fail-gen"));
        assertTrue(sql.getValue().contains("rebuild_id"));
        assertFalse(sql.getValue().contains("IS DISTINCT FROM"));
    }

    @Test
    void dropTableIfExistsDoesNotCallHardDrop() {
        helper.dropTableIfExists(FQN);
        verify(jdbc).execute("DROP TABLE IF EXISTS " + FQN);
        verify(jdbc, never()).execute("DROP TABLE " + FQN);
    }

    @Test
    void deleteFileOtherGenerationsFiltersByFileIdAndRebuildId() {
        when(jdbc.update(anyString(), eq("42"), eq("keep-gen"))).thenReturn(4);
        assertEquals(4, helper.deleteFileOtherGenerations(FQN, "42", "keep-gen"));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(), eq("42"), eq("keep-gen"));
        assertTrue(sql.getValue().contains("file_id"));
        assertTrue(sql.getValue().contains("IS DISTINCT FROM"));
    }

    @Test
    void deleteFileGenerationFiltersByFileIdAndRebuildId() {
        when(jdbc.update(anyString(), eq("42"), eq("fail-gen"))).thenReturn(1);
        assertEquals(1, helper.deleteFileGeneration(FQN, "42", "fail-gen"));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(), eq("42"), eq("fail-gen"));
        assertTrue(sql.getValue().contains("file_id"));
        assertTrue(sql.getValue().contains("rebuild_id"));
    }

    @Test
    void deleteByFileFiltersByFileId() {
        when(jdbc.update(anyString(), eq("42"))).thenReturn(7);
        assertEquals(7, helper.deleteByFile(FQN, "42"));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(), eq("42"));
        assertTrue(sql.getValue().contains("file_id"));
    }
}
