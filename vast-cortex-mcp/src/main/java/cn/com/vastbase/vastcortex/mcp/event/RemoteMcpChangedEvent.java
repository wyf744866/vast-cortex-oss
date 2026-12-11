package cn.com.vastbase.vastcortex.mcp.event;

import org.springframework.context.ApplicationEvent;

/**
 * 远程 MCP 登记变更（更新 / 删除）。Agent 侧据此失效已注册的 MCP client，不反向依赖 agent。
 */
public class RemoteMcpChangedEvent extends ApplicationEvent {

    private final String id;
    /** 变更前的登记名；删除时与 {@link #name} 相同。 */
    private final String previousName;
    private final String name;

    public RemoteMcpChangedEvent(Object source, String id, String previousName, String name) {
        super(source);
        this.id = id;
        this.previousName = previousName;
        this.name = name;
    }

    public String getId() {
        return id;
    }

    public String getPreviousName() {
        return previousName;
    }

    public String getName() {
        return name;
    }
}
