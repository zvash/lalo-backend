package com.lalo.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.dockerjava.api.DockerClient;
import com.lalo.TestImages;
import java.time.Duration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.startupcheck.StartupCheckStrategy;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerStatus;

final class Oasdiff {
    private Oasdiff() {}

    static String assertCompatible(String base, String revision) {
        try (var tool = new GenericContainer<>(TestImages.OASDIFF)
                .withNetworkMode("none")
                .withCopyToContainer(Transferable.of(base), "/base.json")
                .withCopyToContainer(Transferable.of(revision), "/revision.json")
                .withCommand(
                        "breaking",
                        "/base.json",
                        "/revision.json",
                        "--fail-on",
                        "ERR",
                        "--format",
                        "text",
                        "--allow-external-refs=false")
                .withStartupCheckStrategy(new WaitForExit().withTimeout(Duration.ofMinutes(1)))) {
            tool.start();
            var output = tool.getLogs().strip();
            var exitCode = tool.getCurrentContainerInfo().getState().getExitCodeLong();
            assertThat(exitCode)
                    .as("oasdiff exited with code %s%n%s", exitCode, output)
                    .isZero();
            return output;
        }
    }

    // Testcontainers removes failed one-shot containers before we can read their diagnostics.
    // Wait for either exit status, then check it with the complete tool output above.
    private static final class WaitForExit extends StartupCheckStrategy {
        @Override
        public StartupStatus checkStartupState(DockerClient client, String id) {
            return DockerStatus.isContainerStopped(getCurrentState(client, id))
                    ? StartupStatus.SUCCESSFUL
                    : StartupStatus.NOT_YET_KNOWN;
        }
    }
}
