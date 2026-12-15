package cn.com.vastbase.vastcortex.rag.corpus.store;

import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorpusFileStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void countFilesFiltersByPolicyAndSkipsHidden() throws Exception {
        Path corpusDir = tempDir.resolve("manual");
        Files.createDirectories(corpusDir);
        Files.writeString(corpusDir.resolve("a.pdf"), "a");
        Files.writeString(corpusDir.resolve("b.md"), "b");
        Files.writeString(corpusDir.resolve(".DS_Store"), "x");
        Files.writeString(corpusDir.resolve("~$temp.docx"), "x");
        Files.createDirectories(corpusDir.resolve("nested"));
        Files.writeString(corpusDir.resolve("nested/c.pdf"), "c");

        CorpusFileStore store = new CorpusFileStore();
        assertEquals(2, store.countFiles(corpusDir, ChunkPolicyType.MANUAL_PDF_STRUCTURE));
        assertEquals(1, store.countFiles(corpusDir, ChunkPolicyType.RULE_HEADING));
        assertEquals(3, store.scan(corpusDir, ChunkPolicyType.GENERIC_TOKEN).size());
    }

    @Test
    void countFilesMissingDirectoryReturnsZero() throws Exception {
        CorpusFileStore store = new CorpusFileStore();
        assertEquals(0, store.countFiles(tempDir.resolve("missing"), ChunkPolicyType.GENERIC_TOKEN));
    }

    @Test
    void importZipNormalizesDoubleSlashRelativePath(@TempDir Path tempDir) throws Exception {
        Path corpusDir = tempDir.resolve("kb");
        Files.createDirectories(corpusDir);
        Path zipPath = tempDir.resolve("slash.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            zos.putNextEntry(new ZipEntry("docs//guide.md"));
            zos.write("# guide\nbody".getBytes());
            zos.closeEntry();
        }

        CorpusFileStore store = new CorpusFileStore();
        try (var in = Files.newInputStream(zipPath)) {
            CorpusImportResult result = store.importZip(corpusDir, in, ChunkPolicyType.GENERIC_TOKEN);
            assertEquals(1, result.imported().size());
            assertEquals("docs/guide.md", result.imported().get(0));
            assertTrue(Files.isRegularFile(corpusDir.resolve("docs/guide.md")));
        }
        assertEquals(
                "docs/guide.md",
                store.scan(corpusDir, ChunkPolicyType.GENERIC_TOKEN).get(0).relativePath());
    }

    @Test
    void importZipSkipsHiddenAndTempEntries(@TempDir Path tempDir) throws Exception {
        Path corpusDir = tempDir.resolve("faq");
        Files.createDirectories(corpusDir);
        Path zipPath = tempDir.resolve("upload.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            zos.putNextEntry(new ZipEntry("good.md"));
            zos.write("### ok\nbody".getBytes());
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry(".hidden/note.md"));
            zos.write("secret".getBytes());
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("~$temp.md"));
            zos.write("temp".getBytes());
            zos.closeEntry();
        }

        CorpusFileStore store = new CorpusFileStore();
        try (var in = Files.newInputStream(zipPath)) {
            CorpusImportResult result = store.importZip(corpusDir, in, ChunkPolicyType.RULE_HEADING);
            assertEquals(1, result.imported().size());
            assertEquals("good.md", result.imported().get(0));
            assertTrue(result.skipped().stream().anyMatch(s -> s.contains(".hidden/note.md")));
            assertTrue(result.skipped().stream().anyMatch(s -> s.contains("~$temp.md")));
        }
    }

    @Test
    void isHiddenOrTempRelativePathDetectsDotfilesAndOfficeTemp() {
        assertTrue(CorpusFileStore.isHiddenOrTempRelativePath(".DS_Store"));
        assertTrue(CorpusFileStore.isHiddenOrTempRelativePath("nested/.gitkeep"));
        assertTrue(CorpusFileStore.isHiddenOrTempRelativePath("~$doc.docx"));
        assertTrue(CorpusFileStore.isHiddenOrTempRelativePath(".parsed/a.md.txt"));
    }

    @Test
    void scanExcludesParsedArtifactDirectory() throws Exception {
        Path corpusDir = tempDir.resolve("faq");
        Files.createDirectories(corpusDir);
        Files.writeString(corpusDir.resolve("guide.md"), "# guide");
        Path parsedDir = corpusDir.resolve(".parsed");
        Files.createDirectories(parsedDir);
        Files.writeString(parsedDir.resolve("guide.md.txt"), "parsed text");

        CorpusFileStore store = new CorpusFileStore();
        assertEquals(1, store.scan(corpusDir, ChunkPolicyType.GENERIC_TOKEN).size());
        assertEquals("guide.md", store.scan(corpusDir, ChunkPolicyType.GENERIC_TOKEN).get(0).relativePath());
    }
}
