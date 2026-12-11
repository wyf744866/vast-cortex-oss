package cn.com.vastbase.vastcortex.api.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 远程 MCP 端点管理面响应。
 */
@Schema(description = "远程 MCP 端点响应；列表接口对 apiKey 脱敏；探活结果仅影响管理面展示")
public class RemoteMcpResponse {

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @Schema(description = "项目关联（空 = 全项目下发）；仅管理面且非空时序列化，runtime 下发不带")
    private List<String> projects = new ArrayList<>();

    @Schema(description = "端点 ID")
    private String id;

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "MCP 服务 URL")
    private String url;

    @Schema(description = "传输协议：streamable_http 或 sse", example = "streamable_http")
    private String transport;

    @Schema(description = "调用超时（秒）")
    private int timeout;

    @Schema(description = "额外请求头 JSON（可选）")
    private String headers;

    @Schema(description = "API Key（可选）；列表接口脱敏，详情可回显明文以便编辑")
    private String apiKey;

    @Schema(description = "是否启用（由 status=enabled 映射）")
    private boolean enabled;

    @JsonUnwrapped
    @Schema(description = "探活结果；字段平铺为顶层 JSON 键")
    private ProbeView probe = new ProbeView();

    public static RemoteMcpResponse of(String id, String name, String description, String url,
                                       String transport, int timeout, String headers, String apiKey,
                                       boolean enabled) {
        RemoteMcpResponse row = new RemoteMcpResponse();
        row.id = id;
        row.name = name;
        row.description = description;
        row.url = url;
        row.transport = transport;
        row.timeout = timeout;
        row.headers = headers;
        row.apiKey = apiKey;
        row.enabled = enabled;
        return row;
    }

    public static RemoteMcpResponse from(RemoteMcpEndpoint endpoint, String apiKey) {
        RemoteMcpResponse row = of(
                endpoint.getId(),
                endpoint.getName(),
                endpoint.getDescription(),
                endpoint.getEndpoint(),
                endpoint.getProtocol(),
                endpoint.getTimeout(),
                endpoint.getHeaders(),
                apiKey,
                McpDefaults.isEnabledStatus(endpoint.getStatus()));
        row.probe = ProbeView.of(endpoint.getProbe());
        return row;
    }

    public ProbeView getProbe() {
        return probe;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getUrl() {
        return url;
    }

    public String getTransport() {
        return transport;
    }

    public int getTimeout() {
        return timeout;
    }

    public String getHeaders() {
        return headers;
    }

    public String getApiKey() {
        return apiKey;
    }

    public boolean isEnabled() {
        return enabled;
    }


    public List<String> getProjects() {
        return projects;
    }

    public void setProjects(List<String> projects) {
        this.projects = projects;
    }
}
