package cn.com.vastbase.vastcortex.agent.sandbox.probe;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProcessDockerCommandRunnerTest {

    @Test
    void capturesStdoutAndStderrSeparately() {
        ProcessDockerCommandRunner runner = new ProcessDockerCommandRunner();
        try {
            DockerCommandResult result = runner.run(List.of(
                    "sh",
                    "-c",
                    "printf 'out-line'; printf 'err-line' >&2"));
            assertTrue(result.success(), result.stderr());
            assertEquals("out-line", result.stdout());
            assertEquals("err-line", result.stderr());
        } finally {
            runner.shutdown();
        }
    }

    @Test
    void missingCommandReturnsFailureWithoutThrowing() {
        ProcessDockerCommandRunner runner = new ProcessDockerCommandRunner();
        try {
            DockerCommandResult result = runner.run(List.of("vastcortex-missing-docker-cli-xyz"));
            assertEquals(-1, result.exitCode());
            assertTrue(result.stderr() != null && !result.stderr().isBlank());
        } finally {
            runner.shutdown();
        }
    }
}
