package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * 编排 Harness 建壳期不可变规格：内置工具白名单、{@code shell}（execute）开关与
 * {@link AgentRuntimeConfig}。作为 {@link AgentRuntimeRegistry} 缓存键的一部分，
 * 保证会话按快照规格隔离。
 */
public final class AgentHarnessSpec {

    /**
     * 按配置实例身份缓存：同一会话快照对象多轮复用时避免重复 List.copyOf / hash。
     * WeakHashMap 随快照对象回收自动脱落。
     */
    private static final Map<AgentDefinitionConfig, AgentHarnessSpec> FROM_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private final List<String> builtins;
    private final boolean shell;
    private final AgentRuntimeConfig runtime;

    private AgentHarnessSpec(List<String> builtins, boolean shell, AgentRuntimeConfig runtime) {
        this.builtins = builtins;
        this.shell = shell;
        this.runtime = runtime;
    }

    public static AgentHarnessSpec of(
            List<String> builtins, boolean shell, AgentRuntimeConfig runtime) {
        List<String> names = builtins == null
                ? BuiltinToolCatalog.readOnlyDefaults()
                : List.copyOf(builtins);
        AgentRuntimeConfig resolved = Objects.requireNonNullElseGet(
                runtime, AgentRuntimeConfig::defaults);
        return new AgentHarnessSpec(names, shell, resolved);
    }

    public static AgentHarnessSpec from(AgentDefinitionConfig config) {
        if (config == null) {
            return of(BuiltinToolCatalog.readOnlyDefaults(), false, AgentRuntimeConfig.defaults());
        }
        return FROM_CACHE.computeIfAbsent(
                config, c -> of(c.builtins(), c.shell(), c.runtime()));
    }

    public List<String> builtins() {
        return builtins;
    }

    public boolean shell() {
        return shell;
    }

    public AgentRuntimeConfig runtime() {
        return runtime;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AgentHarnessSpec that)) {
            return false;
        }
        return shell == that.shell
                && builtins.equals(that.builtins)
                && runtime.equals(that.runtime);
    }

    @Override
    public int hashCode() {
        return Objects.hash(builtins, shell, runtime);
    }
}
