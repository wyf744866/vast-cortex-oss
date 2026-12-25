package cn.com.vastbase.vastcortex.agent.sandbox.probe;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * 用 {@code docker version} 与 {@code docker image inspect} 做本地探测。
 * 这两条命令都不会拉取缺失镜像。
 */
@Component
public class CliDockerSandboxProbe implements DockerSandboxProbe {

    static final List<String> DAEMON_COMMAND = List.of("docker", "version", "--format", "{{.Server.Version}}");

    private final DockerCommandRunner runner;

    public CliDockerSandboxProbe(DockerCommandRunner runner) {
        this.runner = Objects.requireNonNull(runner, "runner");
    }

    @Override
    public boolean daemonReachable() {
        DockerCommandResult result = runner.run(DAEMON_COMMAND);
        return result.success() && result.stdout() != null && !result.stdout().isBlank();
    }

    @Override
    public boolean imagePresentLocally(String image) {
        if (image == null || image.isBlank()) {
            return false;
        }
        DockerCommandResult result = runner.run(imageInspectCommand(image.trim()));
        return result.success();
    }

    static List<String> imageInspectCommand(String image) {
        return List.of("docker", "image", "inspect", "--format", "{{.Id}}", image);
    }
}
