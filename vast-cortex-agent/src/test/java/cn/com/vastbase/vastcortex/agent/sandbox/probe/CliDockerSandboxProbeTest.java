package cn.com.vastbase.vastcortex.agent.sandbox.probe;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CliDockerSandboxProbeTest {

    @Test
    void probeUsesLocalInspectAndNeverPull() {
        RecordingRunner runner = new RecordingRunner();
        runner.next = new DockerCommandResult(0, "24.0.0\n", "", false);
        CliDockerSandboxProbe probe = new CliDockerSandboxProbe(runner);

        assertTrue(probe.daemonReachable());
        runner.next = new DockerCommandResult(0, "sha256:abc\n", "", false);
        assertTrue(probe.imagePresentLocally("vastcortex-agent-sandbox:3.13"));

        for (List<String> command : runner.commands) {
            assertFalse(command.contains("pull"));
            assertFalse(command.contains("push"));
        }
        assertEquals(CliDockerSandboxProbe.DAEMON_COMMAND, runner.commands.get(0));
        assertEquals(
                CliDockerSandboxProbe.imageInspectCommand("vastcortex-agent-sandbox:3.13"),
                runner.commands.get(1));
        assertEquals(
                List.of(
                        "docker",
                        "image",
                        "inspect",
                        "--format",
                        "{{.Id}}",
                        "vastcortex-agent-sandbox:3.13"),
                runner.commands.get(1));
    }

    private static final class RecordingRunner implements DockerCommandRunner {
        private final List<List<String>> commands = new ArrayList<>();
        private DockerCommandResult next = new DockerCommandResult(1, "", "missing", false);

        @Override
        public DockerCommandResult run(List<String> command) {
            commands.add(List.copyOf(command));
            return next;
        }
    }
}
