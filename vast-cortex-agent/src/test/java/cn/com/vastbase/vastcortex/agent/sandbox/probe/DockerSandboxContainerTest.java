package cn.com.vastbase.vastcortex.agent.sandbox.probe;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 有 Docker 且本地已有沙盒镜像时核对 network/user、工作区可写与会话隔离。
 * 无 Docker 时整类跳过，不让默认 CI 失败。
 */
@EnabledIf("dockerAndImageReady")
class DockerSandboxContainerTest {

    private static final String IMAGE = "vastcortex-agent-sandbox:3.13";

    @TempDir
    Path tempDir;

    static boolean dockerAndImageReady() {
        ProcessDockerCommandRunner runner = new ProcessDockerCommandRunner();
        try {
            CliDockerSandboxProbe probe = new CliDockerSandboxProbe(runner);
            return probe.daemonReachable() && probe.imagePresentLocally(IMAGE);
        } finally {
            runner.shutdown();
        }
    }

    @Test
    void sandboxContainerUsesNoneNetworkAndNonRootUser() {
        ProcessDockerCommandRunner runner = new ProcessDockerCommandRunner();
        try {
            DockerCommandResult run = runner.run(List.of(
                    "docker",
                    "run",
                    "--rm",
                    "--pull=never",
                    "--network=none",
                    "--user=1000:1000",
                    "--pids-limit=256",
                    IMAGE,
                    "id",
                    "-u"));
            assertTrue(run.success(), run.stderr());
            assertEquals("1000", run.stdout().trim());
        } finally {
            runner.shutdown();
        }
    }

    @Test
    void workspaceIsWritableByUid1000() {
        ProcessDockerCommandRunner runner = new ProcessDockerCommandRunner();
        try {
            DockerCommandResult run = runner.run(List.of(
                    "docker",
                    "run",
                    "--rm",
                    "--pull=never",
                    "--network=none",
                    "--user=1000:1000",
                    IMAGE,
                    "sh",
                    "-c",
                    "touch /workspace/ok && cat /workspace/ok && echo written"));
            assertTrue(run.success(), run.stderr());
            assertTrue(run.stdout().contains("written"), run.stdout());
        } finally {
            runner.shutdown();
        }
    }

    @Test
    void dualSessionWorkspacesDoNotShareFiles() throws Exception {
        Path sessionA = Files.createDirectories(tempDir.resolve("session-a"));
        Path sessionB = Files.createDirectories(tempDir.resolve("session-b"));
        Files.setPosixFilePermissions(sessionA, PosixFilePermissions.fromString("rwxrwxrwx"));
        Files.setPosixFilePermissions(sessionB, PosixFilePermissions.fromString("rwxrwxrwx"));

        ProcessDockerCommandRunner runner = new ProcessDockerCommandRunner();
        try {
            DockerCommandResult writeA = runner.run(List.of(
                    "docker",
                    "run",
                    "--rm",
                    "--pull=never",
                    "--network=none",
                    "--user=1000:1000",
                    "-v",
                    sessionA.toAbsolutePath() + ":/workspace:rw",
                    IMAGE,
                    "sh",
                    "-c",
                    "echo session-a > /workspace/secret.txt"));
            assertTrue(writeA.success(), writeA.stderr());

            DockerCommandResult readB = runner.run(List.of(
                    "docker",
                    "run",
                    "--rm",
                    "--pull=never",
                    "--network=none",
                    "--user=1000:1000",
                    "-v",
                    sessionB.toAbsolutePath() + ":/workspace:rw",
                    IMAGE,
                    "sh",
                    "-c",
                    "cat /workspace/secret.txt"));
            assertFalse(readB.success(), "session B must not see session A workspace files");
            assertFalse(Files.exists(sessionB.resolve("secret.txt")));
            assertEquals("session-a", Files.readString(sessionA.resolve("secret.txt")).trim());
        } finally {
            runner.shutdown();
        }
    }
}
