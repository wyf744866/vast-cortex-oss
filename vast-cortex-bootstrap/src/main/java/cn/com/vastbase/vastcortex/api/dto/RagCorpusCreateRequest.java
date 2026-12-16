package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * 创建 MANAGED 场景知识库请求。
 */
@Schema(description = "创建 MANAGED 场景知识库")
public class RagCorpusCreateRequest {

    @NotBlank
    @Schema(description = "场景库唯一 key（小写、下划线）", example = "demo_kb", requiredMode = Schema.RequiredMode.REQUIRED)
    private String key;

    @NotBlank
    @Schema(description = "显示名称", example = "演示知识库", requiredMode = Schema.RequiredMode.REQUIRED)
    private String displayName;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "检索过滤维度键名列表", example = "[\"source_db\"]")
    private List<String> filterKeys;

    @Schema(description = "切块策略类型；省略时默认 GENERIC_TOKEN",
            allowableValues = {"RULE_HEADING", "MANUAL_PDF_STRUCTURE", "GENERIC_TOKEN"})
    private String chunkPolicyType;

    @Schema(description = "切块策略 JSON 参数")
    private String chunkPolicyParams;

    @Schema(description = "MANAGED 分块预设，省略时为 general",
            allowableValues = {"general", "separator", "qa", "book", "laws", "semantic"},
            example = "general")
    private String chunkPresetId;

    @Schema(description = "默认检索 topK", example = "5")
    private int topK;

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<String> getFilterKeys() {
        return filterKeys;
    }

    public void setFilterKeys(List<String> filterKeys) {
        this.filterKeys = filterKeys;
    }

    public String getChunkPolicyType() {
        return chunkPolicyType;
    }

    public void setChunkPolicyType(String chunkPolicyType) {
        this.chunkPolicyType = chunkPolicyType;
    }

    public String getChunkPolicyParams() {
        return chunkPolicyParams;
    }

    public void setChunkPolicyParams(String chunkPolicyParams) {
        this.chunkPolicyParams = chunkPolicyParams;
    }

    public String getChunkPresetId() {
        return chunkPresetId;
    }

    public void setChunkPresetId(String chunkPresetId) {
        this.chunkPresetId = chunkPresetId;
    }

    public int getTopK() {
        return topK;
    }

    public void setTopK(int topK) {
        this.topK = topK;
    }
}
