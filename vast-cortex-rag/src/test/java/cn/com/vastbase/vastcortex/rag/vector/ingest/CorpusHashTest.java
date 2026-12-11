package cn.com.vastbase.vastcortex.rag.vector.ingest;

import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CorpusHashTest {

    @TempDir
    Path tempDir;

    @Test
    void sameSizeContentChangeAltersHash() throws Exception {
        Path ruleDir = tempDir.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        Files.createDirectories(ruleDir);
        Files.writeString(ruleDir.resolve("rule.md"), "NUMBER(10,2)");
        String before = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.RULE_DIRECTORY);

        Files.writeString(ruleDir.resolve("rule.md"), "NUMBER(10,3)");
        String after = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.RULE_DIRECTORY);

        assertEquals(before.length(), after.length());
        assertNotEquals(before, after);
    }

    @Test
    void unchangedContentKeepsSameHash() throws Exception {
        Path ruleDir = tempDir.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        Files.createDirectories(ruleDir);
        Files.writeString(ruleDir.resolve("rule.md"), "stable");
        String first = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.RULE_DIRECTORY);
        String second = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.RULE_DIRECTORY);
        assertEquals(first, second);
    }

    @Test
    void ruleSubtreeChangeDoesNotAffectManualHash() throws Exception {
        Path ruleDir = tempDir.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        Files.createDirectories(ruleDir);
        Files.writeString(ruleDir.resolve("rule.md"), "a");
        Path manualDir = tempDir.resolve(BundledCorpusKeys.MANUAL_DIRECTORY + "/3.0.9");
        Files.createDirectories(manualDir);
        Files.writeString(manualDir.resolve("manual.txt"), "m");

        String manualBefore = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.MANUAL_DIRECTORY);

        // 改规则子树内容，手册子树不动
        Files.writeString(ruleDir.resolve("rule.md"), "b");
        String manualAfter = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.MANUAL_DIRECTORY);

        assertEquals(manualBefore, manualAfter);
    }

    @Test
    void hiddenFilesDoNotAlterHash() throws Exception {
        Path manualDir = tempDir.resolve(BundledCorpusKeys.MANUAL_DIRECTORY + "/3.0.9");
        Files.createDirectories(manualDir);
        Files.writeString(manualDir.resolve("guide.pdf"), "%PDF-fake");
        String before = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.MANUAL_DIRECTORY);

        Files.writeString(tempDir.resolve(BundledCorpusKeys.MANUAL_DIRECTORY + "/.DS_Store"), "mac junk");
        String after = VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.MANUAL_DIRECTORY);

        assertEquals(before, after);
    }

    @Test
    void missingSubdirYieldsEmptyHash() {
        // 手册子目录不存在时返回空串（不抛）
        assertEquals("", VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.MANUAL_DIRECTORY));
    }

    /**
     * 指纹只吃相对 knowledgeRoot 的路径：同一语料内容挂在不同绝对根下必须得到相同 hash，
     * 否则换机器 / 改挂载点会误触发全量重嵌入。
     */
    @Test
    void sameRelativeTreeUnderDifferentAbsoluteRootsYieldsSameHash(@TempDir Path otherRoot) throws Exception {
        String content = "CREATE TYPE foo AS OBJECT (id NUMBER);";
        Path left = writeRule(tempDir, content);
        Path right = writeRule(otherRoot, content);

        assertNotEquals(left.toAbsolutePath().normalize(), right.toAbsolutePath().normalize());
        assertEquals(
                VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.RULE_DIRECTORY),
                VectorCorpusLifecycle.corpusHash(otherRoot, BundledCorpusKeys.RULE_DIRECTORY));
    }

    /**
     * 读文件失败不得返回时间戳哨兵（那会让每次启动 hash「变化」并误触发重建）；
     * 必须向上抛，由调用方标记 FAILED。
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void unreadableFileFailsFastInsteadOfTimestampSentinel() throws Exception {
        Path ruleDir = tempDir.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        Files.createDirectories(ruleDir);
        Path file = ruleDir.resolve("locked.md");
        Files.writeString(file, "secret");
        Files.setPosixFilePermissions(file, EnumSet.noneOf(PosixFilePermission.class));
        try {
            assertThrows(IllegalStateException.class,
                    () -> VectorCorpusLifecycle.corpusHash(tempDir, BundledCorpusKeys.RULE_DIRECTORY));
        } finally {
            Files.setPosixFilePermissions(file, EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        }
    }

    private static Path writeRule(Path knowledgeRoot, String content) throws Exception {
        Path ruleDir = knowledgeRoot.resolve(BundledCorpusKeys.RULE_DIRECTORY);
        Files.createDirectories(ruleDir);
        Path file = ruleDir.resolve("rule.md");
        Files.writeString(file, content);
        return knowledgeRoot;
    }
}
