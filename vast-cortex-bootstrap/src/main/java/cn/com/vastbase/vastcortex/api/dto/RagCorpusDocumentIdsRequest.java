package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * MANAGED 语料文件批量动作 id 列表。
 */
@Schema(description = "MANAGED 语料文件 id 列表（批量动作）")
public class RagCorpusDocumentIdsRequest {

    public static final int MAX_IDS = 100;

    @NotNull
    @Size(max = MAX_IDS, message = "ids must contain at most 100 items")
    @Schema(description = "台账行 id 列表", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<String> ids;

    public List<String> getIds() {
        return ids;
    }

    public void setIds(List<String> ids) {
        this.ids = ids;
    }
}