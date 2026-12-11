package cn.com.vastbase.vastcortex.rag.corpus.bundled.rule;

import cn.com.vastbase.vastcortex.common.model.SourceDbType;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusDocumentLoader;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * convert-rule 语料加载：按 {@code ###} 切分成块，写入 source_db metadata。
 * 表即语料边界（每语料一张向量表），不再写 {@code corpus} metadata。
 */
@Component
public class RuleChunkLoader implements CorpusDocumentLoader {

    private static final String HEADING_PREFIX = "### ";

    @Override
    public CorpusKey corpusKey() {
        return BundledCorpusKeys.RULE;
    }

    @Override
    public List<Document> load(Path knowledgeRoot) throws IOException {
        return loadDirectory(knowledgeRoot, BundledCorpusKeys.RULE_DIRECTORY);
    }

    public List<Document> loadDirectory(Path knowledgeRoot, String directoryName) throws IOException {
        List<Document> out = new ArrayList<>();
        Path dir = knowledgeRoot.resolve(directoryName);
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> paths = Files.list(dir)) {
            List<Path> files = paths.filter(RuleChunkLoader::isIngestibleMarkdown).toList();
            for (Path file : files) {
                String sourceDb = SourceDbType.inferFromFileName(file.getFileName().toString());
                String text = Files.readString(file);
                out.addAll(splitRuleBlocks(text, sourceDb, file.getFileName().toString()));
            }
        }
        return out;
    }

    private static boolean isIngestibleMarkdown(Path path) {
        String fileName = path.getFileName().toString();
        if (!fileName.endsWith(".md")) {
            return false;
        }
        return !CorpusFileStore.isHiddenOrTempRelativePath(fileName);
    }

    static List<Document> splitRuleBlocks(String text, String sourceDb, String fileName) {
        List<Document> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        String[] lines = text.split("\\R", -1);
        StringBuilder block = null;
        for (String line : lines) {
            if (line.startsWith(HEADING_PREFIX)) {
                flushRuleBlock(out, block, sourceDb, fileName);
                block = new StringBuilder();
                block.append(line).append('\n');
                continue;
            }
            if (block != null) {
                block.append(line).append('\n');
            }
        }
        flushRuleBlock(out, block, sourceDb, fileName);
        return out;
    }

    private static void flushRuleBlock(List<Document> out, StringBuilder block, String sourceDb, String fileName) {
        if (block == null) {
            return;
        }
        String content = block.toString().trim();
        if (content.isEmpty()) {
            return;
        }
        out.add(new Document(content, Map.of(
                "source_db", sourceDb,
                "file", fileName)));
    }
}
