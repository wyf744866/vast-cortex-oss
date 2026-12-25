package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent 定义 HTTP 出参。
 * <p>
 * 管理面详情 / 列表用 {@link #from}（含 config 与审计字段）；
 * 对话页选择器用 {@link #summary} / {@link #summaries}（仅标识与启停态）。
 */
@Schema(description = "Agent 定义；详情含 config 与审计字段，选择器摘要可省略")
public class AgentDefinitionResponse {

    @Schema(description = "对外 agentId / slug", example = "ops-assistant")
    private String agentId;

    @Schema(description = "展示名")
    private String name;

    @Schema(description = "说明；可空")
    private String description;

    @Schema(description = "是否启用；禁用后不可新建绑定会话")
    private boolean enabled;

    @Schema(description = "定义声明的远程 MCP name；选择器只读展示，对话请求体不得覆盖")
    private List<String> mcps;

    @Schema(description = "生效沙盒模式；选择器摘要只读，缺省 LOCAL")
    private String sandboxMode;

    @Schema(description = "配置（驼峰）；选择器摘要不返回")
    private AgentDefinitionConfig config;

    @Schema(description = "创建人用户 id；选择器摘要不返回")
    private String createdBy;

    @Schema(description = "最近更新人用户 id；选择器摘要不返回")
    private String updatedBy;

    @Schema(description = "创建时间 epoch ms；选择器摘要不返回")
    private long createdAt;

    @Schema(description = "最近更新时间 epoch ms；选择器摘要不返回")
    private long updatedAt;

    /** 管理面完整视图。 */
    public static AgentDefinitionResponse from(AgentDefinitionView view) {
        AgentDefinitionResponse out = summary(view);
        out.config = view.config();
        out.createdBy = view.createdBy();
        out.updatedBy = view.updatedBy();
        out.createdAt = view.createdAtEpochMs();
        out.updatedAt = view.updatedAtEpochMs();
        return out;
    }

    /** 对话页选择器摘要（无 config / 审计字段）。 */
    public static AgentDefinitionResponse summary(AgentDefinitionView view) {
        AgentDefinitionResponse out = new AgentDefinitionResponse();
        out.agentId = view.agentId();
        out.name = view.name();
        out.description = view.description();
        out.enabled = view.enabled();
        if (view.config() == null) {
            out.mcps = List.of();
            out.sandboxMode = "LOCAL";
        } else {
            out.mcps = new ArrayList<>(view.config().mcps());
            out.sandboxMode = view.config().sandbox().mode();
        }
        return out;
    }

    public static List<AgentDefinitionResponse> summaries(List<AgentDefinitionView> views) {
        List<AgentDefinitionResponse> out = new ArrayList<>(views.size());
        for (AgentDefinitionView view : views) {
            out.add(summary(view));
        }
        return out;
    }

    public String getAgentId() {
        return agentId;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<String> getMcps() {
        return mcps;
    }

    public String getSandboxMode() {
        return sandboxMode;
    }

    public AgentDefinitionConfig getConfig() {
        return config;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }
}
