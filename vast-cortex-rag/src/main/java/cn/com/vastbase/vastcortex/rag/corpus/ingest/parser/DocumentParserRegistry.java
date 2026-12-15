package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class DocumentParserRegistry {

    private final Map<String, DocumentParser> byExtension;

    public DocumentParserRegistry(List<DocumentParser> parsers) {
        Map<String, DocumentParser> map = new HashMap<>();
        if (parsers != null) {
            for (DocumentParser parser : parsers) {
                List<String> exts = parser.extensions();
                if (exts == null || exts.isEmpty()) {
                    throw new IllegalStateException(
                            "DocumentParser must declare at least one extension: "
                                    + parser.getClass().getName());
                }
                for (String raw : exts) {
                    if (raw == null || raw.isBlank()) {
                        continue;
                    }
                    String ext = raw.toLowerCase();
                    DocumentParser existing = map.put(ext, parser);
                    if (existing != null) {
                        throw new IllegalStateException("Duplicate DocumentParser for extension: " + ext);
                    }
                }
            }
        }
        this.byExtension = Map.copyOf(map);
    }

    public Optional<DocumentParser> find(String extension) {
        if (extension == null || extension.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(byExtension.get(extension.toLowerCase()));
    }

    public List<String> supportedExtensions() {
        List<String> out = new ArrayList<>(byExtension.keySet());
        Collections.sort(out);
        return List.copyOf(out);
    }
}
