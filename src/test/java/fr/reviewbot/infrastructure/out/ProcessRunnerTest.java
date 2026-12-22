package fr.reviewbot.infrastructure.out;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProcessRunnerTest {

    private static final Map<String, String> ENV = Map.of("PATH", "/usr/bin:/bin", "FOO", "bar");

    @TempDir
    Path directory;

    private ProcessRunner.Result run(String script, Duration timeout, int max) throws Exception {
        return ProcessRunner.run(List.of("sh", "-c", script), directory, ENV, timeout, max);
    }

    @Test
    void capturesExitCodeAndBothOutputs() throws Exception {
        var result = run("echo $FOO; echo oops >&2; exit 3", Duration.ofSeconds(10), 1000);

        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output()).contains("bar").contains("oops");
        assertThat(result.timedOut()).isFalse();
    }

    @Test
    void onlyTheGivenEnvironmentIsVisible() throws Exception {
        var result = run("env", Duration.ofSeconds(10), 10_000);

        assertThat(result.output()).contains("FOO=bar").doesNotContain("HOME=").doesNotContain("USER=");
    }

    @Test
    void runsInTheGivenDirectory() throws Exception {
        var result = run("pwd", Duration.ofSeconds(10), 1000);

        assertThat(result.output().strip()).isEqualTo(directory.toRealPath().toString());
    }

    @Test
    void aTimeoutKillsTheProcessAndItsChildren() throws Exception {
        long start = System.nanoTime();

        var result = run("sleep 30 & sleep 30", Duration.ofMillis(500), 1000);

        assertThat(result.timedOut()).isTrue();
        assertThat(result.exitCode()).isEqualTo(-1);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void longOutputIsTruncatedWithoutBlockingTheProcess() throws Exception {
        var result = run("yes | head -c 200000", Duration.ofSeconds(10), 100);

        assertThat(result.exitCode()).isZero();
        assertThat(result.output()).contains("sortie tronquée");
        assertThat(result.output().length()).isLessThan(300);
    }

    @Test
    void aMissingProgramIsAnIoProblem() {
        assertThatThrownBy(() -> ProcessRunner.run(List.of("programme-inexistant-xyz"), directory, ENV,
                Duration.ofSeconds(5), 100)).isInstanceOf(IOException.class);
    }

    @Test
    void anInterruptionKillsTheProcessAndIsPropagated() throws Exception {
        Thread caller = Thread.currentThread();
        Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                return;
            }
            caller.interrupt();
        });

        assertThatThrownBy(() -> ProcessRunner.run(List.of("sleep", "30"), directory, ENV, Duration.ofSeconds(60), 10))
                .isInstanceOf(InterruptedException.class);
        assertThat(Thread.interrupted()).isFalse();
    }
}

