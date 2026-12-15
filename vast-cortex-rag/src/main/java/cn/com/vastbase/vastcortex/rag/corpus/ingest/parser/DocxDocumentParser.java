package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * DOCX：抽取段落与表格单元格文本。
 */
@Component
public class DocxDocumentParser implements DocumentParser {

    @Override
    public List<String> extensions() {
        return List.of("docx");
    }

    @Override
    public List<Document> parse(CorpusFileRef file) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (InputStream in = Files.newInputStream(file.absolutePath());
             XWPFDocument doc = new XWPFDocument(in)) {
            for (XWPFParagraph paragraph : doc.getParagraphs()) {
                appendLine(sb, paragraph.getText());
            }
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    StringBuilder rowText = new StringBuilder();
                    for (XWPFTableCell cell : row.getTableCells()) {
                        String cellText = cell.getText();
                        if (cellText == null || cellText.isBlank()) {
                            continue;
                        }
                        if (rowText.length() > 0) {
                            rowText.append('\t');
                        }
                        rowText.append(cellText.trim());
                    }
                    appendLine(sb, rowText.toString());
                }
            }
        }
        String text = sb.toString().trim();
        if (text.isEmpty()) {
            return List.of();
        }
        return List.of(new Document(text, Map.of(
                "file", file.fileName(),
                "relative_path", file.relativePath())));
    }

    private static void appendLine(StringBuilder sb, String line) {
        if (line == null || line.isBlank()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(line.trim());
    }
}
