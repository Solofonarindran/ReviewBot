package fr.reviewbot.service;

import fr.reviewbot.application.port.out.Checkout;
import fr.reviewbot.application.port.out.SandboxPort;
import fr.reviewbot.domain.model.ModalEnum;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SandboxModelTest {

    @TempDir
    Path directory;

    @Test
    void aMountMustLiveUnderTmp() {
        assertThat(new SandboxPort.Mount(directory, "/tmp/m2").target()).isEqualTo("/tmp/m2");
        assertThatThrownBy(() -> new SandboxPort.Mount(directory, "/etc/m2")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SandboxPort.Mount(directory, "/tmp/../etc"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aCommandNeedsAProgramAndATimeout() {
        assertThatThrownBy(() -> new SandboxPort.Command(directory, List.of(), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SandboxPort.Command(directory, List.of("--version"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SandboxPort.Command(directory, List.of("true"), Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        var command = new SandboxPort.Command(directory, List.of("true"), Duration.ofSeconds(1));
        assertThat(command.writable()).isFalse();
        assertThat(command.mounts()).isEmpty();
    }

    @Test
    void resultStatusFollowsOutcomeAndExitCode() {
        var ok = new SandboxPort.Result(SandboxPort.Outcome.COMPLETED, 0, "", Duration.ZERO);
        var failed = new SandboxPort.Result(SandboxPort.Outcome.COMPLETED, 1, "", Duration.ZERO);
        var late = new SandboxPort.Result(SandboxPort.Outcome.TIMEOUT, -1, "", Duration.ZERO);

        assertThat(ok.toRunStatus()).isEqualTo(ModalEnum.RunStatus.OK);
        assertThat(ok.succeeded()).isTrue();
        assertThat(failed.toRunStatus()).isEqualTo(ModalEnum.RunStatus.FAILED);
        assertThat(late.toRunStatus()).isEqualTo(ModalEnum.RunStatus.TIMEOUT);
        assertThat(late.succeeded()).isFalse();
    }

    @Test
    void closingACheckoutDeletesTheTreeAndIsRepeatable() throws Exception {
        Path root = Files.createDirectories(directory.resolve("checkout/src/main"));
        Files.writeString(root.resolve("A.java"), "class A {}");
        Path outside = Files.writeString(directory.resolve("outside.txt"), "garder");
        Files.createSymbolicLink(directory.resolve("checkout/lien"), outside);
        var checkout = new Checkout(directory.resolve("checkout"));

        checkout.close();
        checkout.close();

        assertThat(directory.resolve("checkout")).doesNotExist();
        assertThat(outside).exists();
    }

    @Test
    void deleteQuietlyIgnoresMissingFolders() {
        Checkout.deleteQuietly(directory.resolve("n-existe-pas"));
    }
}
