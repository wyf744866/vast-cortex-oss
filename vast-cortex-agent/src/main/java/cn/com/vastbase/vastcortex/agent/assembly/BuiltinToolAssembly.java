package cn.com.vastbase.vastcortex.agent.assembly;

import io.agentscope.core.tool.Toolkit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 建壳之后的内置工具裁剪。Skill 工具和 MCP 不在目录里，这里不动它们。
 * <p>
 * 测一测的删除由 {@code tools.json} deny 在 Harness 建壳时完成；可选按同一份 deny 验收。
 * 编排不套 {@code tools.json}，按定义名单从目录里删。
 */
public final class BuiltinToolAssembly {

    private BuiltinToolAssembly() {
    }

    /** 验收测一测壳上 {@code deny} 名单中的工具已被 ToolFilter 卸掉。 */
    public static void assertDeniedToolsAbsent(Toolkit toolkit, List<String> deny) {
        if (toolkit == null) {
            throw new IllegalStateException("toolkit is required");
        }
        if (deny == null || deny.isEmpty()) {
            return;
        }
        List<String> present = new ArrayList<>();
        for (String name : deny) {
            if (name != null && toolkit.getTool(name) != null) {
                present.add(name);
            }
        }
        if (!present.isEmpty()) {
            throw new IllegalStateException("tools.json deny tools remained on probe shell: " + present);
        }
    }

    /**
     * 目录内只保留 {@code selected}。选中的名字必须已经在壳上，否则建壳失败。
     */
    public static void retainSelected(Toolkit toolkit, List<String> selected) {
        if (toolkit == null) {
            throw new IllegalStateException("toolkit is required");
        }
        Set<String> keep = new HashSet<>();
        if (selected != null) {
            keep.addAll(selected);
        }
        for (String name : BuiltinToolCatalog.all()) {
            if (keep.contains(name)) {
                continue;
            }
            if (toolkit.getTool(name) != null) {
                toolkit.removeTool(name);
            }
        }
        List<String> missing = new ArrayList<>();
        for (String name : keep) {
            if (toolkit.getTool(name) == null) {
                missing.add(name);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("builtin tools were not registered: " + missing);
        }
    }
}
