package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 更新会话元数据：{@code pinned} 与 {@code title} 至少提供一个。
 */
@Schema(description = "更新 Agent 会话元数据；pinned 与 title 至少提供一个")
public class AgentSessionPatchRequest {

    @Schema(description = "是否置顶")
    private Boolean pinned;

    @Schema(description = "会话标题")
    private String title;

    public Boolean getPinned() {
        return pinned;
    }

    public void setPinned(Boolean pinned) {
        this.pinned = pinned;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }
}
