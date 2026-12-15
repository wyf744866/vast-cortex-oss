package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

@Component
public class MdDocumentParser implements DocumentParser {

    @Override
    public List<String> extensions() {
        return List.of("md", "markdown");
    }

    @Override
    public List<Document> parse(CorpusFileRef file) throws IOException {
        String text = Files.readString(file.absolutePath());
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return List.of(new Document(text.trim(), Map.of(
                "file", file.fileName(),
                "relative_path", file.relativePath())));
    }
}
