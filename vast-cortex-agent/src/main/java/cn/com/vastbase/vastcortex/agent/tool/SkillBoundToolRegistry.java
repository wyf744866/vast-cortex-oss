package cn.com.vastbase.vastcortex.agent.tool;

import io.agentscope.core.tool.AgentTool;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 业务 Skill 绑定工具的单一来源（开源版：无内置 convert/verify 工具）。
 */
@Component
public class SkillBoundToolRegistry {

    private final Map<String, AgentTool> byName = Map.of();

    public AgentTool get(String toolName) {
        if (toolName == null || toolName.isBlank()) {
            return null;
        }
        return byName.get(toolName.trim());
    }

    public Map<String, AgentTool> all() {
        return byName;
    }
}