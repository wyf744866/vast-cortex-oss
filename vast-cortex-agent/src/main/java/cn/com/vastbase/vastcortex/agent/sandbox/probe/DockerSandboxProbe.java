package cn.com.vastbase.vastcortex.agent.sandbox.probe;

/**
 * Docker daemon 连通性与本地-only 镜像存在性检查。实现 SHALL NOT 触发 {@code docker pull}。
 */
public interface DockerSandboxProbe {

    /**
     * 探测本机 Docker daemon 是否可达。
     *
     * @return {@code true} 表示 daemon 可响应只读探测命令
     */
    boolean daemonReachable();

    /**
     * 检查镜像是否已在本机加载，不触发拉取。
     *
     * @param image 镜像引用
     * @return {@code true} 表示本地已有该镜像
     */
    boolean imagePresentLocally(String image);
}
