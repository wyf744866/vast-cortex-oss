package cn.com.vastbase.vastcortex.mcp.service;

import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;

import java.util.List;
import java.util.Map;

/**
 * MCP 服务器登记。只登记 http / sse；可供本进程内部客户端（如沙箱验证）按登记字段发起
 * {@code tools/call}。不托管 MCP server，也不代理端侧与远程 MCP 之间的会话。
 */
public interface RemoteMcpService {

    List<RemoteMcpEndpoint> list();

    List<RemoteMcpEndpoint> listEnabled();

    /** 只读全量列表，不触发探活调度（矩阵等聚合读取用）。 */
    List<RemoteMcpEndpoint> listQuiet();

    RemoteMcpEndpoint get(String id);

    /**
     * 按登记 {@code name} 解析唯一 enabled 条目。缺失、disabled 或同名多条 enabled 时拒绝。
     */
    RemoteMcpEndpoint requireEnabledByName(String name);

    RemoteMcpEndpoint create(RemoteMcpEndpoint endpoint);

    RemoteMcpEndpoint update(RemoteMcpEndpoint endpoint);

    void delete(String id);

    void refreshProbe(String id);

    /** 单条 MCP 的项目标注：空 = 全项目下发，非空 = 仅标注项目。 */
    List<String> listProjects(String id);

    /** 全量标注：mcpId → 项目名列表（矩阵聚合用）。 */
    Map<String, List<String>> listProjectAnnotations();

    /** 覆盖式保存项目标注；变更会影响下发切片，递增配置 revision。 */
    void saveProjects(String id, List<String> projects);
}
