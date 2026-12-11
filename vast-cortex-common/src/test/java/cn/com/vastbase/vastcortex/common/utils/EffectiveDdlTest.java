package cn.com.vastbase.vastcortex.common.utils;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 改写产物是否含可执行 DDL：按语句前缀白名单（CREATE/ALTER/…）判定，
 * 不靠全局剥注释（避免行注释内孤立块注释标记误吞；也挡住 markdown/纯文字假成功）。
 */
class EffectiveDdlTest {

    @Test
    void commentOnlyLineIsNotExecutable() {
        assertFalse(EffectiveDdl.hasExecutableSql(
                "-- EXCLUDE 约束 t_excl_gist_c_excl 在 Vastbase 中不受支持，已丢弃"));
    }

    @Test
    void deferredCommentBlockIsNotExecutable() {
        String ddl = """
                -- DEFERRED: CHECK 约束 tff_sha256 依赖 sha256()，目标库不支持
                -- ALTER TABLE ida_pgairew0001.t_fail_func_check ADD CONSTRAINT tff_sha256 CHECK ((sha256(b) IS NOT NULL));
                """;
        assertFalse(EffectiveDdl.hasExecutableSql(ddl));
    }

    @Test
    void blankAndWhitespaceAreNotExecutable() {
        assertFalse(EffectiveDdl.hasExecutableSql(null));
        assertFalse(EffectiveDdl.hasExecutableSql(""));
        assertFalse(EffectiveDdl.hasExecutableSql("   \n\t  "));
        assertFalse(EffectiveDdl.hasExecutableSql(";"));
        assertFalse(EffectiveDdl.hasExecutableSql(";;\n;"));
    }

    @Test
    void blockCommentOnlyIsNotExecutable() {
        assertFalse(EffectiveDdl.hasExecutableSql("/* discarded constraint */"));
        assertFalse(EffectiveDdl.hasExecutableSql("/* a */\n/* b */"));
    }

    @Test
    void hashCommentAndProseAreNotExecutable() {
        assertFalse(EffectiveDdl.hasExecutableSql("# discarded exclude constraint"));
        assertFalse(EffectiveDdl.hasExecutableSql("对象级丢弃：EXCLUDE 在目标库不受支持，已延迟。"));
    }

    @Test
    void markdownFenceWithoutDdlIsNotExecutable() {
        assertFalse(EffectiveDdl.hasExecutableSql("""
                ```sql
                -- only comments inside fence
                ```
                """));
    }

    @Test
    void orphanBlockMarkerInsideLineCommentDoesNotSwallowFollowingAlter() {
        // 旧实现先剥 /* */，会把「行注释里的孤立 /*」当成块注释起点，吞掉后面的真 DDL
        String ddl = """
                -- note: unsupported /*
                ALTER TABLE ida.t1 ADD CONSTRAINT ck CHECK (id > 0);
                """;
        assertTrue(EffectiveDdl.hasExecutableSql(ddl));
    }

    @Test
    void realAlterWithLeadingCommentIsExecutable() {
        String ddl = """
                -- 说明：以下为改写后约束
                ALTER TABLE ida.t_fail_func_check ADD CONSTRAINT tff_box CHECK (box(p) = '(0,0),(0,0)'::box);
                """;
        assertTrue(EffectiveDdl.hasExecutableSql(ddl));
    }

    @Test
    void createTableWithoutConstraintsIsExecutable() {
        assertTrue(EffectiveDdl.hasExecutableSql(
                "CREATE TABLE ida.t1 (id int, b bytea);"));
    }

    @Test
    void mixedBlockCommentAndDdlIsExecutable() {
        assertTrue(EffectiveDdl.hasExecutableSql(
                "/* note */\nCREATE INDEX idx ON t(c);"));
    }

    @Test
    void markdownFencedAlterIsExecutable() {
        assertTrue(EffectiveDdl.hasExecutableSql("""
                ```sql
                ALTER TABLE ida.t1 ADD COLUMN x int;
                ```
                """));
    }

    @Test
    void semicolonInsideLineCommentDoesNotCutFollowingAlter() {
        assertTrue(EffectiveDdl.hasExecutableSql(
                "-- DEFERRED: sha256() 不支持; 见说明\nALTER TABLE ida.t1 ADD CONSTRAINT ck CHECK (id > 0);"));
    }

    @Test
    void semicolonInsideHashCommentDoesNotCutFollowingCreate() {
        assertTrue(EffectiveDdl.hasExecutableSql(
                "# dropped; see docs\nCREATE TABLE t (id int);"));
    }

    @Test
    void semicolonInsideBlockCommentDoesNotCutFollowingCreate() {
        assertTrue(EffectiveDdl.hasExecutableSql(
                "/* 丢弃;转 ALTER;由人工补建 */\nCREATE TABLE ida.t1 (id int);"));
    }

    @Test
    void fullwidthSemicolonInCommentStillAllowsFollowingAlter() {
        assertTrue(EffectiveDdl.hasExecutableSql(
                "-- DEFERRED：不支持；见说明\nALTER TABLE ida.t1 ADD COLUMN x int;"));
    }

    @Test
    void proseMentioningAlterIsNotExecutable() {
        assertFalse(EffectiveDdl.hasExecutableSql(
                "请手工执行 ALTER TABLE 补建该约束。"));
    }

    @Test
    void proseLineThenCreateIsExecutable() {
        assertTrue(EffectiveDdl.hasExecutableSql(
                "以下是改写结果：\nCREATE TABLE t (id int);"));
    }

    @Test
    void extractExecutableSqlFromFence() {
        Optional<String> out = EffectiveDdl.extractExecutableSql("""
                说明
                ```sql
                CREATE TABLE t(a int);
                ```
                """);
        assertTrue(out.isPresent());
        assertEquals("CREATE TABLE t(a int);", out.get());
    }

    @Test
    void extractExecutableSqlFromDropPrefix() {
        String raw = "DROP TABLE IF EXISTS t;\nCREATE TABLE t(a int);";
        assertEquals(Optional.of(raw), EffectiveDdl.extractExecutableSql(raw));
    }

    @Test
    void extractExecutableSqlKeepsBeginRollbackWrapper() {
        String raw = "BEGIN;\nCREATE TABLE t(a int);\nSELECT 1 FROM t LIMIT 1;\nROLLBACK;";
        assertEquals(Optional.of(raw), EffectiveDdl.extractExecutableSql(raw));
    }

    @Test
    void beginOnlyIsNotExecutableForConvert() {
        // convert 不得把纯事务壳当成改写产物落地
        assertFalse(EffectiveDdl.hasExecutableSql("BEGIN;\nROLLBACK;"));
        assertFalse(EffectiveDdl.hasExecutableSql("BEGIN;"));
    }

    @Test
    void beginThenCreateIsStillExecutableForConvert() {
        assertTrue(EffectiveDdl.hasExecutableSql(
                "BEGIN;\nCREATE TABLE t(a int);\nROLLBACK;"));
    }

    @Test
    void extractExecutableSqlRejectsProseOnly() {
        assertTrue(EffectiveDdl.extractExecutableSql("抱歉，无法生成").isEmpty());
    }
}
