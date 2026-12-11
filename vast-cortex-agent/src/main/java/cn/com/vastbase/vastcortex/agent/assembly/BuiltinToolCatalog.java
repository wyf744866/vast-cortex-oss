package cn.com.vastbase.vastcortex.agent.assembly;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import io.agentscope.harness.agent.tool.ShellExecuteTool;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AgentScope 内置工具目录。测一测和编排都从这里取名字，不从 {@code tools.json} 推导编排名单。
 * {@code execute} 不在目录内：由配置 {@code shell} 能力位派生，不进 {@code builtins}。
 */
public final class BuiltinToolCatalog {

    /**
     * 会写盘的内置工具（编排 builtins / UI 分组用）。
     * 测一测写禁令由 classpath {@code tools.json} 的 deny 单独控制，不与此强制同集。
     */
    public static final List<String> WRITE_TOOLS = List.of(
            "write_file",
            "edit_file",
            "memory_save");

    /**
     * 不写盘、也不会拉起子 Agent。编排定义省略 {@code builtins} 时用这组。
     */
    public static final List<String> READ_ONLY_DEFAULTS = List.of(
            "read_file",
            "grep_files",
            "glob_files",
            "list_files",
            "memory_search",
            "memory_get",
            "session_search",
            "session_list",
            "session_history",
            "web_fetch",
            "web_search");

    /** 不写文件，但会拉起或取消子 Agent。测一测因空 allow 保留；编排默认不勾。 */
    public static final List<String> SUBAGENT_TOOLS = List.of(
            "agent_spawn",
            "agent_send",
            "agent_list",
            "task_output",
            "task_list",
            "task_cancel");

    private static final List<String> ALL = allNames();
    private static final Set<String> ALL_SET = new LinkedHashSet<>(ALL);

    private BuiltinToolCatalog() {
    }

    public static List<String> all() {
        return ALL;
    }

    public static List<String> readOnlyDefaults() {
        return READ_ONLY_DEFAULTS;
    }

    public static boolean contains(String name) {
        return name != null && ALL_SET.contains(name);
    }

    /** Shell 工具名（不在 {@link #all()} 内）。 */
    public static String shellToolName() {
        return ShellExecuteTool.NAME;
    }

    public static boolean isShellTool(String name) {
        return ShellExecuteTool.NAME.equals(name);
    }

    public static void requireKnown(List<String> names) {
        if (names == null) {
            return;
        }
        for (String name : names) {
            if (isShellTool(name)) {
                throw new VastCortexBadRequestException(
                        "config.builtins must not include execute; use config.shell");
            }
            if (!contains(name)) {
                throw new VastCortexBadRequestException("unknown builtin: " + name);
            }
        }
    }

    private static List<String> allNames() {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        names.addAll(WRITE_TOOLS);
        names.addAll(READ_ONLY_DEFAULTS);
        names.addAll(SUBAGENT_TOOLS);
        return List.copyOf(names);
    }
}
