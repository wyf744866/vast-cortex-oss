package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentActionResult;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * MANAGED 语料文件批量动作受理结果（202）。
 */
@Schema(description = "MANAGED 文件动作受理结果")
public class RagCorpusDocumentActionResponse {

    @Schema(description = "已受理的台账 id")
    private List<String> accepted;

    @Schema(description = "未受理项及原因")
    private List<SkippedItem> skipped;

    public static RagCorpusDocumentActionResponse from(CorpusDocumentActionResult result) {
        RagCorpusDocumentActionResponse r = new RagCorpusDocumentActionResponse();
        List<String> accepted = new ArrayList<>();
        for (Long id : result.accepted()) {
            accepted.add(String.valueOf(id));
        }
        r.accepted = accepted;
        List<SkippedItem> skipped = new ArrayList<>();
        for (CorpusDocumentActionResult.SkippedItem item : result.skipped()) {
            skipped.add(new SkippedItem(String.valueOf(item.id()), item.reason()));
        }
        r.skipped = skipped;
        return r;
    }

    public List<String> getAccepted() {
        return accepted;
    }

    public List<SkippedItem> getSkipped() {
        return skipped;
    }

    @Schema(description = "跳过的文件")
    public static class SkippedItem {

        @Schema(description = "台账 id")
        private String id;

        @Schema(description = "跳过原因")
        private String reason;

        public SkippedItem() {
        }

        public SkippedItem(String id, String reason) {
            this.id = id;
            this.reason = reason;
        }

        public String getId() {
            return id;
        }

        public String getReason() {
            return reason;
        }
    }
}