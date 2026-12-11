package cn.com.vastbase.vastcortex.mcp.probe;

import java.util.ArrayList;
import java.util.List;

/**
 * MCP tools/list 摘要。
 */
public class McpProbeSummary {

    private int total;
    private List<ToolItem> tools = new ArrayList<>();

    public int getTotal() {
        return total;
    }

    public void setTotal(int total) {
        this.total = total;
    }

    public List<ToolItem> getTools() {
        return tools;
    }

    public void setTools(List<ToolItem> tools) {
        if (tools == null) {
            this.tools = new ArrayList<>();
            return;
        }
        this.tools = tools;
    }

    public static class ToolItem {
        private String name;
        private String description;

        public ToolItem() {
        }

        public ToolItem(String name, String description) {
            this.name = name;
            this.description = description;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }
    }
}
