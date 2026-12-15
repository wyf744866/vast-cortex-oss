package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusDocumentConstants;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParser;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParserRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * MANAGED 文件解析：写 {@code .parsed/} 产物，更新台账状态。
 */
@Service
public class CorpusDocumentParseService {

    private static final Logger log = LoggerFactory.getLogger(CorpusDocumentParseService.class);

    private final CorpusDocumentLedgerService ledgerService;
    private final DocumentParserRegistry parserRegistry;

    public CorpusDocumentParseService(
            CorpusDocumentLedgerService ledgerService,
            DocumentParserRegistry parserRegistry) {
        this.ledgerService = ledgerService;
        this.parserRegistry = parserRegistry;
    }

    /**
     * 执行已抢占为 {@code PARSING} 的解析任务。
     *
     * @param reparse 是否为重新解析（成功时清向量）
     */
    public void executeParse(CorpusKey corpusKey, Path corpusDir, Long documentId, boolean reparse) {
        Optional<CorpusDocumentRecord> optional = ledgerService.findById(documentId);
        if (optional.isEmpty()) {
            return;
        }
        CorpusDocumentRecord row = optional.get();
        if (!CorpusDocumentStatus.PARSING.name().equals(row.getStatus())) {
            return;
        }
        Path source = corpusDir.resolve(row.getRelativePath()).normalize();
        try {
            if (!Files.isRegularFile(source)) {
                failParsing(row, "源文件不存在");
                return;
            }
            String ext = extensionOf(row.getRelativePath());
            Optional<DocumentParser> parser = parserRegistry.find(ext);
            if (parser.isEmpty()) {
                failParsing(row, "不支持的扩展名: ." + ext);
                return;
            }
            CorpusFileRef ref = new CorpusFileRef(row.getRelativePath(), source);
            List<Document> docs = parser.get().parse(ref);
            String text = joinText(docs);
            if (text == null || text.isBlank()) {
                failParsing(row, "未提取到文本");
                return;
            }
            String parsedRel = CorpusDocumentConstants.parsedRelativePath(row.getRelativePath());
            Path parsedAbs = corpusDir.resolve(parsedRel).normalize();
            writeAtomically(parsedAbs, text);
            Instant now = Instant.now();
            if (reparse) {
                ledgerService.deleteVectorsForFile(corpusKey, row.getId());
                row.setActiveGeneration(null);
                row.setChunkCount(null);
                row.setIndexedAt(null);
            }
            row.setParsedPath(parsedRel);
            row.setStatus(CorpusDocumentStatus.PARSED.name());
            row.setErrorMessage(null);
            row.setParsedAt(now);
            row.setUpdatedAt(now);
            ledgerService.update(row);
            log.info("[{}] parsed document id={} path={}", corpusKey, documentId, row.getRelativePath());
        } catch (Exception e) {
            log.error("[{}] parse failed for document id={}: {}", corpusKey, documentId, e.getMessage(), e);
            failParsing(row, truncate(e.getMessage()));
        }
    }

    private void failParsing(CorpusDocumentRecord row, String message) {
        row.setStatus(CorpusDocumentStatus.ERROR_PARSING.name());
        row.setErrorMessage(message);
        row.setUpdatedAt(Instant.now());
        ledgerService.update(row);
    }

    private static void writeAtomically(Path target, String text) throws IOException {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String joinText(List<Document> docs) {
        if (docs == null || docs.isEmpty()) {
            return "";
        }
        return docs.stream()
                .map(Document::getText)
                .filter(t -> t != null && !t.isBlank())
                .collect(Collectors.joining("\n\n"));
    }

    private static String extensionOf(String relativePath) {
        String name = Path.of(relativePath).getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase();
    }

    private static String truncate(String message) {
        if (message == null) {
            return "parse failed";
        }
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }
}
