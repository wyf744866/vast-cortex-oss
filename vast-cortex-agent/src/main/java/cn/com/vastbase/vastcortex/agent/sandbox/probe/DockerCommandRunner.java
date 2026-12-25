package cn.com.vastbase.vastcortex.agent.sandbox.probe;

import java.util.List;

/**
 * 可替换的 Docker CLI 执行端口。实现 SHALL NOT 调用 {@code docker pull}。
 */
public interface DockerCommandRunner {

    /**
     * 执行一条本机 Docker CLI 命令。
     *
     * @param command 完整命令行，含 {@code docker} 本身
     * @return 退出码与标准输出/错误；超时或无法启动时以失败结果返回
     */
    DockerCommandResult run(List<String> command);
}
