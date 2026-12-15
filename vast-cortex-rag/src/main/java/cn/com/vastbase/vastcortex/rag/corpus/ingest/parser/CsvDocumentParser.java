package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * CSV：整文件按 UTF-8 文本读入，不做表结构语义切分。
 */
@Component
public class CsvDocumentParser implements DocumentParser {

    @Override
    public List<String> extensions() {
        return List.of("csv");
    }

    @Override
    public List<Document> parse(CorpusFileRef file) throws IOException {
        String text = Files.readString(file.absolutePath(), StandardCharsets.UTF_8);
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return List.of(new Document(text.trim(), Map.of(
                "file", file.fileName(),
                "relative_path", file.relativePath())));
    }
}
