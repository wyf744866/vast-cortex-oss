package cn.com.vastbase.vastcortex.rag.corpus.bundled.rule;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RuleChunkLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void loadSkipsHiddenAndTempMarkdown() throws Exception {
        Path ruleDir = tempDir.resolve("convert-rule");
        Files.createDirectories(ruleDir);
        Files.writeString(ruleDir.resolve("visible.md"), "### Block\ncontent\n");
        Files.writeString(ruleDir.resolve(".hidden.md"), "### Hidden\nsecret\n");
        Files.writeString(ruleDir.resolve("~$temp.md"), "### Temp\ntemp\n");

        RuleChunkLoader loader = new RuleChunkLoader();
        List<Document> docs = loader.load(tempDir);

        assertEquals(1, docs.size());
        assertEquals("visible.md", docs.get(0).getMetadata().get("file"));
    }
}
