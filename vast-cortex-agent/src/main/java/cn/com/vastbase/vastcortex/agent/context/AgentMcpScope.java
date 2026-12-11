package cn.com.vastbase.vastcortex.agent.context;

import java.util.List;

/**
 * 本轮允许的 MCP server 名（登记 name），写入 {@link io.agentscope.core.agent.RuntimeContext}。
 * 空列表表示不可见任何 MCP 工具。
 */
public final class AgentMcpScope {

    private final List<String> serverNames;

    public AgentMcpScope(List<String> serverNames) {
        this.serverNames = serverNames == null ? List.of() : List.copyOf(serverNames);
    }

    public List<String> serverNames() {
        return serverNames;
    }

    public boolean allows(String serverName) {
        if (serverName == null || serverName.isBlank()) {
            return false;
        }
        return serverNames.contains(serverName);
    }
}
