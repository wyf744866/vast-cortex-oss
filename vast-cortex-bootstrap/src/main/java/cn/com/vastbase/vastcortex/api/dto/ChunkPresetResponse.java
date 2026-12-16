package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetEntry;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 分块预设目录的一条。
 */
@Schema(description = "分块预设")
public class ChunkPresetResponse {

    @Schema(description = "预设 id", example = "general")
    private String id;

    @Schema(description = "展示名", example = "通用")
    private String displayName;

    @Schema(description = "用途说明")
    private String description;

    public static ChunkPresetResponse from(ChunkPresetEntry entry) {
        ChunkPresetResponse response = new ChunkPresetResponse();
        if (entry == null) {
            response.id = "";
            response.displayName = "";
            response.description = "";
            return response;
        }
        response.id = entry.id() == null ? "" : entry.id();
        response.displayName = entry.displayName() == null ? "" : entry.displayName();
        response.description = entry.description() == null ? "" : entry.description();
        return response;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }
}
