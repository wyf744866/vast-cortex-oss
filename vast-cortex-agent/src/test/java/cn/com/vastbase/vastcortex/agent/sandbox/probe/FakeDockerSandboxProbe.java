package cn.com.vastbase.vastcortex.agent.sandbox.probe;

import java.util.HashSet;
import java.util.Set;

/**
 * 单测用探活：不调用真实 Docker。
 */
public final class FakeDockerSandboxProbe implements DockerSandboxProbe {

    private boolean reachable;
    private final Set<String> images = new HashSet<>();
    private int daemonChecks;
    private int imageChecks;

    public FakeDockerSandboxProbe reachable(boolean reachable) {
        this.reachable = reachable;
        return this;
    }

    public FakeDockerSandboxProbe withImage(String image) {
        images.add(image);
        return this;
    }

    public FakeDockerSandboxProbe withoutImage(String image) {
        images.remove(image);
        return this;
    }

    public int daemonChecks() {
        return daemonChecks;
    }

    public int imageChecks() {
        return imageChecks;
    }

    @Override
    public boolean daemonReachable() {
        daemonChecks++;
        return reachable;
    }

    @Override
    public boolean imagePresentLocally(String image) {
        imageChecks++;
        return reachable && images.contains(image);
    }
}
