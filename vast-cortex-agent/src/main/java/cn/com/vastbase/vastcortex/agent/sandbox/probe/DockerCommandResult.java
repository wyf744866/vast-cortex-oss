package cn.com.vastbase.vastcortex.agent.sandbox.probe;

/**
 * 本机 Docker CLI 一次调用的结果。探测路径只跑只读命令。
 */
public record DockerCommandResult(int exitCode, String stdout, String stderr, boolean timedOut) {

    /**
     * 命令是否在超时前以退出码 0 结束。
     *
     * @return {@code true} 表示成功
     */
    public boolean success() {
        return !timedOut && exitCode == 0;
    }
}
