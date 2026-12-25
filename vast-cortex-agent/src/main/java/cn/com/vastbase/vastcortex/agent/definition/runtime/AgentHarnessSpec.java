package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRuntimeConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;

import java.util.List;
import java.util.Objects;

/**
 * 编排 Harness 建壳期不可变规格：内置工具白名单、{@code shell}（execute）开关、
 * {@link AgentRuntimeConfig} 与沙盒规格。作为 {@link AgentRuntimeRegistry} 缓存键的一部分，
 * 保证会话按快照规格隔离。
 */
public final class AgentHarnessSpec {

    private final List<String> builtins;
    private final boolean shell;
    private final AgentRuntimeConfig runtime;
    private final String sandboxMode;
    private final String sandboxImage;
    private final String sandboxIsolationScope;

    private AgentHarnessSpec(
            List<String> builtins,
            boolean shell,
            AgentRuntimeConfig runtime,
            String sandboxMode,
            String sandboxImage,
            String sandboxIsolationScope) {
        this.builtins = builtins;
        this.shell = shell;
        this.runtime = runtime;
        this.sandboxMode = sandboxMode;
        this.sandboxImage = sandboxImage;
        this.sandboxIsolationScope = sandboxIsolationScope;
    }

    public static AgentHarnessSpec of(
            List<String> builtins, boolean shell, AgentRuntimeConfig runtime) {
        return of(
                builtins,
                shell,
                runtime,
                AgentSandboxConfig.MODE_LOCAL,
                "",
                AgentSandboxConfig.ISOLATION_USER);
    }

    public static AgentHarnessSpec of(
            List<String> builtins,
            boolean shell,
            AgentRuntimeConfig runtime,
            String sandboxMode,
            String sandboxImage,
            String sandboxIsolationScope) {
        List<String> names = builtins == null
                ? BuiltinToolCatalog.readOnlyDefaults()
                : List.copyOf(builtins);
        AgentRuntimeConfig resolved = Objects.requireNonNullElseGet(
                runtime, AgentRuntimeConfig::defaults);
        AgentSandboxConfig sandbox = AgentSandboxConfig.of(
                sandboxMode, sandboxImage, sandboxIsolationScope);
        String image = sandbox.dockerMode() ? sandbox.image() : "";
        return new AgentHarnessSpec(
                names,
                shell,
                resolved,
                sandbox.mode(),
                image,
                sandbox.isolationScope());
    }

    public static AgentHarnessSpec from(AgentDefinitionConfig config) {
        return from(config, AgentProperties.Sandbox.DEFAULT_IMAGE);
    }

    public static AgentHarnessSpec from(AgentDefinitionConfig config, String defaultImage) {
        if (config == null) {
            return of(BuiltinToolCatalog.readOnlyDefaults(), false, AgentRuntimeConfig.defaults());
        }
        AgentSandboxConfig sandbox = config.sandbox();
        String image = "";
        if (sandbox.dockerMode()) {
            image = sandbox.resolvedImage(defaultImage);
        }
        return of(
                config.builtins(),
                config.shell(),
                config.runtime(),
                sandbox.mode(),
                image,
                sandbox.isolationScope());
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

    public String sandboxMode() {
        return sandboxMode;
    }

    public String sandboxImage() {
        return sandboxImage;
    }

    public String sandboxIsolationScope() {
        return sandboxIsolationScope;
    }

    public boolean dockerSandbox() {
        return AgentSandboxConfig.MODE_DOCKER.equals(sandboxMode);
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
                && runtime.equals(that.runtime)
                && sandboxMode.equals(that.sandboxMode)
                && sandboxImage.equals(that.sandboxImage)
                && sandboxIsolationScope.equals(that.sandboxIsolationScope);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                builtins, shell, runtime, sandboxMode, sandboxImage, sandboxIsolationScope);
    }
}
