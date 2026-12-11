package cn.com.vastbase.vastcortex.agent.definition.runtime;

/**
 * 编排壳表面：控制台与对外各一份壳，因文件隔离粒度在建壳时固化。
 */
public enum AgentRuntimeSurface {

    /** 控制台编排会话：与定义共享工作区（Harness 默认 USER 隔离）。 */
    CONSOLE,

    /** 对外 AG-UI / Agent Protocol：会话级文件隔离。 */
    PUBLIC;

    /** {@code null} 视为控制台表面。 */
    public static AgentRuntimeSurface orConsole(AgentRuntimeSurface surface) {
        return surface == null ? CONSOLE : surface;
    }
}
