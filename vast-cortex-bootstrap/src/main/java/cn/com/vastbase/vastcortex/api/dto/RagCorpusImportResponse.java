package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusImportResult;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 语料导入结果响应。
 */
@Schema(description = "语料导入结果")
public class RagCorpusImportResponse {

    @Schema(description = "成功落盘的相对路径列表")
    private List<String> imported;

    @Schema(description = "zip 内跳过的不支持扩展名等")
    private List<String> skipped;

    public static RagCorpusImportResponse from(CorpusImportResult result) {
        RagCorpusImportResponse r = new RagCorpusImportResponse();
        r.imported = new ArrayList<>(result.imported());
        r.skipped = new ArrayList<>(result.skipped());
        return r;
    }

    public List<String> getImported() {
        return imported;
    }

    public List<String> getSkipped() {
        return skipped;
    }
}
