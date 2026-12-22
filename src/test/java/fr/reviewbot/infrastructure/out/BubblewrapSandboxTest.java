package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.SandboxPort;
import fr.reviewbot.domain.model.ModalEnum;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BubblewrapSandboxTest {

    @TempDir
    Path directory;

    /** Un faux « bwrap » : ignore les options d'isolation et lance la commande qui suit {@code --chdir}. */
    private Path fakeBwrap() throws IOException {
        Path script = directory.resolve("fake-bwrap");
        Files.writeString(script, """
                #!/bin/sh
                while [ $# -gt 0 ]; do
                  if [ "$1" = "--chdir" ]; then shift 2; exec "$@"; fi
                  shift
                done
                exit 0
                """);
        assertThat(script.toFile().setExecutable(true)).isTrue();
        return script;
    }

    private BubblewrapSandbox fakeSandbox() throws IOException {
        return new BubblewrapSandbox(new BubblewrapSandbox.Settings(fakeBwrap().toString(), "", 0, 0, 0, 1000));
    }

    private Path work() throws IOException {
        return Files.createDirectories(directory.resolve("work"));
    }

    // ---- ligne de commande

    @Test
    void commandLineIsolatesAndLimits() throws Exception {
        var sandbox = new BubblewrapSandbox(new BubblewrapSandbox.Settings("bwrap", "prlimit", 5, 1000, 2000, 100));
        var command = new SandboxPort.Command(work(), List.of("mvn", "-o", "test"), Duration.ofSeconds(10), false,
                List.of(new SandboxPort.Mount(directory, "/tmp/m2")));

        List<String> line = sandbox.commandLine(command);

        assertThat(line.subList(0, 5)).containsExactly("prlimit", "--core=0", "--cpu=5", "--as=1000", "--fsize=2000");
        assertThat(line).contains("bwrap", "--unshare-all", "--die-with-parent", "--clearenv", "--ro-bind");
        assertThat(line).doesNotContain("--bind");
        assertThat(line.subList(line.size() - 3, line.size())).containsExactly("mvn", "-o", "test");
        int chdir = line.indexOf("--chdir");
        assertThat(line.get(chdir + 1)).isEqualTo("/tmp/work");
        assertThat(line.indexOf("/tmp/m2")).isGreaterThan(line.indexOf("--tmpfs")).isLessThan(chdir);
    }

    @Test
    void writableCommandsGetAWritableWorkDirectory() throws Exception {
        var sandbox = new BubblewrapSandbox(new BubblewrapSandbox.Settings("bwrap", "", 0, 0, 0, 100));
        var command = new SandboxPort.Command(work(), List.of("true"), Duration.ofSeconds(1), true, List.of());

        List<String> line = sandbox.commandLine(command);

        assertThat(line).contains("--bind").doesNotContain("prlimit");
        assertThat(line.get(0)).isEqualTo("bwrap");
        assertThat(line.get(line.indexOf("--bind") + 2)).isEqualTo("/tmp/work");
    }

    @Test
    void zeroLimitsAreNotPassedToPrlimit() throws Exception {
        var sandbox = new BubblewrapSandbox(new BubblewrapSandbox.Settings("bwrap", "prlimit", 0, 0, 0, 100));

        List<String> line = sandbox.commandLine(new SandboxPort.Command(work(), List.of("true"), Duration.ofSeconds(1)));

        assertThat(line).contains("--core=0").noneMatch(a -> a.startsWith("--cpu") || a.startsWith("--as"));
    }

    // ---- exécution avec un faux bwrap

    @Test
    void runsTheCommandAndReportsItsResult() throws Exception {
        var sandbox = fakeSandbox();
        assertThat(sandbox.available()).isTrue();

        var result = sandbox.run(new SandboxPort.Command(work(), List.of("sh", "-c", "echo salut; exit 2"),
                Duration.ofSeconds(10)));

        assertThat(result.outcome()).isEqualTo(SandboxPort.Outcome.COMPLETED);
        assertThat(result.exitCode()).isEqualTo(2);
        assertThat(result.output()).contains("salut");
        assertThat(result.succeeded()).isFalse();
        assertThat(result.toRunStatus()).isEqualTo(ModalEnum.RunStatus.FAILED);
    }

    @Test
    void successMapsToOk() throws Exception {
        var result = fakeSandbox().run(new SandboxPort.Command(work(), List.of("true"), Duration.ofSeconds(10)));

        assertThat(result.succeeded()).isTrue();
        assertThat(result.toRunStatus()).isEqualTo(ModalEnum.RunStatus.OK);
    }

    @Test
    void aTooLongCommandIsKilledAndReportedAsTimeout() throws Exception {
        var result = fakeSandbox().run(new SandboxPort.Command(work(), List.of("sleep", "30"), Duration.ofMillis(400)));

        assertThat(result.outcome()).isEqualTo(SandboxPort.Outcome.TIMEOUT);
        assertThat(result.toRunStatus()).isEqualTo(ModalEnum.RunStatus.TIMEOUT);
        assertThat(result.succeeded()).isFalse();
    }

    @Test
    void aMissingWorkDirectoryIsRefused() throws Exception {
        var sandbox = fakeSandbox();

        assertThatThrownBy(() -> sandbox.run(new SandboxPort.Command(directory.resolve("absent"), List.of("true"),
                Duration.ofSeconds(1)))).isInstanceOf(IOException.class).hasMessageContaining("introuvable");
    }

    // ---- disponibilité

    @Test
    void missingBubblewrapMakesTheSandboxUnavailable() throws Exception {
        var sandbox = new BubblewrapSandbox(new BubblewrapSandbox.Settings("/inexistant/bwrap", "", 0, 0, 0, 100));

        assertThat(sandbox.available()).isFalse();
        assertThat(sandbox.state()).contains("introuvable");
        assertThatThrownBy(() -> sandbox.run(new SandboxPort.Command(work(), List.of("true"), Duration.ofSeconds(1))))
                .isInstanceOf(IOException.class).hasMessageContaining("Sandbox indisponible");
    }

    @Test
    void disabledUserNamespacesAreExplained() throws Exception {
        Path script = directory.resolve("refusing-bwrap");
        Files.writeString(script, "#!/bin/sh\necho 'bwrap: No permissions to create new namespace'\nexit 1\n");
        assertThat(script.toFile().setExecutable(true)).isTrue();
        var sandbox = new BubblewrapSandbox(new BubblewrapSandbox.Settings(script.toString(), "", 0, 0, 0, 100));

        assertThat(sandbox.available()).isFalse();
        assertThat(sandbox.state()).contains("No permissions").contains("espaces de noms");
    }

    @Test
    void settingsRefuseNonsense() {
        assertThatThrownBy(() -> new BubblewrapSandbox.Settings(" ", "", 0, 0, 0, 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BubblewrapSandbox.Settings("bwrap", "", -1, 0, 0, 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BubblewrapSandbox.Settings("bwrap", "", 0, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(BubblewrapSandbox.Settings.defaults().bwrap()).isEqualTo("bwrap");
    }

    // ---- avec le vrai bubblewrap (ignorés si la machine ne l'a pas ou l'interdit)

    private BubblewrapSandbox realSandbox() {
        var sandbox = new BubblewrapSandbox(BubblewrapSandbox.Settings.defaults());
        Assumptions.assumeTrue(sandbox.available(), "bubblewrap indisponible : " + sandbox.state());
        return sandbox;
    }

    @Test
    void realSandboxHasNoNetworkInterface() throws Exception {
        var result = realSandbox().run(new SandboxPort.Command(work(), List.of("cat", "/proc/net/dev"),
                Duration.ofSeconds(20)));

        assertThat(result.succeeded()).isTrue();
        assertThat(result.output().lines().filter(line -> line.contains(":"))).hasSize(1);
        assertThat(result.output()).contains("lo:");
    }

    @Test
    void realSandboxHidesTheHomeAndTheHostTmp() throws Exception {
        Path marker = Files.createTempFile("reviewbot-marker-", ".txt");
        try {
            var sandbox = realSandbox();

            var tmp = sandbox.run(new SandboxPort.Command(work(), List.of("ls", "/tmp"), Duration.ofSeconds(20)));
            var home = sandbox.run(new SandboxPort.Command(work(), List.of("ls", "-A", "/home"), Duration.ofSeconds(20)));

            assertThat(tmp.output()).doesNotContain(marker.getFileName().toString());
            assertThat(home.output().strip()).isEmpty();
        } finally {
            Files.deleteIfExists(marker);
        }
    }

    @Test
    void realSandboxIsReadOnlyUnlessAskedOtherwise() throws Exception {
        var sandbox = realSandbox();
        Path work = work();

        var refused = sandbox.run(new SandboxPort.Command(work, List.of("touch", "x.txt"), Duration.ofSeconds(20)));
        var allowed = sandbox.run(new SandboxPort.Command(work, List.of("touch", "y.txt"), Duration.ofSeconds(20), true,
                List.of()));

        assertThat(refused.succeeded()).isFalse();
        assertThat(work.resolve("x.txt")).doesNotExist();
        assertThat(allowed.succeeded()).isTrue();
        assertThat(work.resolve("y.txt")).exists();
    }

    @Test
    void realSandboxShowsExtraMountsReadOnly() throws Exception {
        var sandbox = realSandbox();
        Path repository = Files.createDirectories(directory.resolve("m2"));
        Files.writeString(repository.resolve("lib.jar"), "x");
        var mounts = List.of(new SandboxPort.Mount(repository, "/tmp/m2"));

        var read = sandbox.run(new SandboxPort.Command(work(), List.of("cat", "/tmp/m2/lib.jar"),
                Duration.ofSeconds(20), false, mounts));
        var write = sandbox.run(new SandboxPort.Command(work(), List.of("touch", "/tmp/m2/new.jar"),
                Duration.ofSeconds(20), true, mounts));

        assertThat(read.output().strip()).isEqualTo("x");
        assertThat(write.succeeded()).isFalse();
        assertThat(repository.resolve("new.jar")).doesNotExist();
    }
}

