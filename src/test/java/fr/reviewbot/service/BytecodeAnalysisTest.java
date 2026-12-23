package fr.reviewbot.service;

import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BytecodeAnalysisTest {

    private static final Review REVIEW = new Review(7L, 1, "5", "t", "a", "s", "m", "abc123",
            ModalEnum.ReviewStatus.RUNNING, ModalEnum.Verdict.PENDING, 0, 0, 0, Unset.PERCENT, "", "", "",
            Unset.INSTANT, Unset.INSTANT, Unset.INSTANT);
    private static final Repository REPOSITORY =
            Repository.create(ModalEnum.Platform.GITHUB, "o/r", "https://github.com/o/r.git", "", "");
    private static final Diffe DIFF = new Diffe(List.of(new FileDiff("src/main/java/a/b/C.java", "",
            ModalEnum.ChangeKind.MODIFIED, false, List.of(new Hunk(3, 6, List.of(5, 12))))));
    private static final String JAVAC_OUTPUT = """
            src/main/java/a/b/C.java:12: warning: [UnusedVariable] The local variable 'x' is never read.
            src/main/java/a/b/C.java:40: warning: [UnusedVariable] ailleurs, hors de la PR
            """;

    @TempDir
    Path directory;

    private final List<AnalysisRun> saved = new ArrayList<>();
    private final List<Path> roots = new ArrayList<>();
    private final List<SandboxPort.Command> commands = new ArrayList<>();
    private boolean available = true;
    private boolean produceSpotbugs = true;
    private boolean produceClasspath = true;
    private int mavenExit = 0;
    private int javacExit = 1;
    private SandboxPort.Outcome outcome = SandboxPort.Outcome.COMPLETED;
    private IOException cloneError;
    private Path errorProneJar;

    private final AnalysisRunStore store = new AnalysisRunStore() {
        @Override
        public AnalysisRun save(AnalysisRun run) {
            var stored = new AnalysisRun(saved.size() + 1, run.reviewId(), run.tool(), run.status(),
                    run.findingsCount(), run.durationMs(), run.errorMessage(), run.startedAt(), run.finishedAt());
            saved.add(stored);
            return stored;
        }

        @Override
        public Optional<AnalysisRun> findById(long id) {
            return saved.stream().filter(r -> r.id() == id).findFirst();
        }

        @Override
        public List<AnalysisRun> findByReviewId(long reviewId) {
            return List.copyOf(saved);
        }
    };

    private final RepositoryCloner cloner = (access, url, sha) -> {
        if (cloneError != null) {
            throw cloneError;
        }
        Path root = Files.createTempDirectory("bytecode-analysis-");
        roots.add(root);
        write(root, "src/main/java/a/b/C.java", "class C {}");
        return new Checkout(root);
    };

    private final SandboxPort sandbox = new SandboxPort() {
        @Override
        public boolean available() {
            return available;
        }

        @Override
        public String state() {
            return "bwrap absent";
        }

        @Override
        public Result run(Command command) throws IOException {
            commands.add(command);
            String line = String.join(" ", command.arguments());
            if (outcome == Outcome.TIMEOUT) {
                return new Result(Outcome.TIMEOUT, -1, "", Duration.ofMinutes(1));
            }
            if (line.contains("spotbugs-maven-plugin")) {
                if (produceSpotbugs) {
                    write(command.directory(), "target/spotbugsXml.xml", BuildReportsTest.SPOTBUGS);
                }
                return new Result(Outcome.COMPLETED, mavenExit, "BUILD FAILURE x", Duration.ofSeconds(2));
            }
            if (line.contains("dependency:build-classpath")) {
                if (produceClasspath) {
                    write(command.directory(), "target/reviewbot-classpath.txt", "/tmp/m2/a.jar:/tmp/m2/b.jar\n");
                }
                return new Result(Outcome.COMPLETED, produceClasspath ? 0 : 1, "no cp", Duration.ofSeconds(1));
            }
            return new Result(Outcome.COMPLETED, javacExit, JAVAC_OUTPUT, Duration.ofSeconds(3));
        }
    };

    private BytecodeAnalysis analysis;

    private static void write(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @BeforeEach
    void create() throws IOException {
        errorProneJar = Files.writeString(directory.resolve("ep.jar"), "jar");
        analysis = new BytecodeAnalysis(cloner, sandbox, store, Clock.systemUTC(), settings(errorProneJar.toString()));
    }

    private static BytecodeAnalysis.Settings settings(String jar) {
        return new BytecodeAnalysis.Settings("mvn", "", "", Path.of("/home/x/.m2/repository"), "4.9.8.1", jar,
                Duration.ofMinutes(5));
    }

    private static ReviewContext context(ReviewConfig config) {
        return new ReviewContext(REVIEW, REPOSITORY, config, DIFF);
    }

    private AnalysisRun run(ModalEnum.Tool tool) {
        return saved.stream().filter(r -> r.tool() == tool).findFirst().orElseThrow();
    }

    @Test
    void bugsOnChangedLinesBecomeFindingsForBothTools() throws Exception {
        var found = analysis.analyze(context(ReviewConfig.defaults()));

        var spotbugs = found.stream().filter(f -> f.source().equals("SPOTBUGS")).toList();
        var errorProne = found.stream().filter(f -> f.source().equals("ERRORPRONE")).toList();
        assertThat(spotbugs).hasSize(1);
        assertThat(spotbugs.get(0).ruleId()).isEqualTo("NP_NULL_ON_SOME_PATH");
        assertThat(spotbugs.get(0).severity()).isEqualTo(ModalEnum.Severity.MAJOR);
        assertThat(spotbugs.get(0).category()).isEqualTo(ModalEnum.Category.BUG);
        assertThat(spotbugs.get(0).filePath()).isEqualTo("src/main/java/a/b/C.java");
        assertThat(spotbugs.get(0).lineStart()).isEqualTo(5);
        assertThat(errorProne).hasSize(1);
        assertThat(errorProne.get(0).lineStart()).isEqualTo(12);
        assertThat(errorProne.get(0).severity()).isEqualTo(ModalEnum.Severity.MINOR);
        assertThat(errorProne.get(0).title()).startsWith("[UnusedVariable]");
        assertThat(found).allMatch(f -> f.inDiff());
        assertThat(found).extracting(f -> f.fingerprint()).doesNotHaveDuplicates();
    }

    @Test
    void eachToolLeavesARunAndItsFindingsPointToIt() throws Exception {
        var found = analysis.analyze(context(ReviewConfig.defaults()));

        assertThat(saved).hasSize(2);
        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.OK);
        for (var finding : found) {
            assertThat(finding.analysisRunId()).isEqualTo(run(ModalEnum.Tool.valueOf(finding.source())).id());
        }
        assertThat(run(ModalEnum.Tool.SPOTBUGS).errorMessage()).contains("1 sur des lignes de la PR");
    }

    @Test
    void theCommandsRunOnTheCloneInTheSandbox() throws Exception {
        analysis.analyze(context(ReviewConfig.defaults()));

        assertThat(commands).hasSize(3);
        assertThat(commands).allMatch(c -> c.writable() && c.directory().equals(roots.get(0)));
        assertThat(commands.get(0).arguments()).contains("-o", "-Dmaven.repo.local=/tmp/m2",
                "com.github.spotbugs:spotbugs-maven-plugin:4.9.8.1:spotbugs");
        assertThat(commands.get(1).arguments()).contains("dependency:build-classpath");
        var javac = commands.get(2);
        assertThat(javac.arguments().get(0)).isEqualTo("javac");
        assertThat(javac.arguments()).anyMatch(a -> a.startsWith("-J--add-exports="));
        assertThat(javac.arguments()).contains("@target/reviewbot-errorprone.args");
        assertThat(javac.mounts()).extracting(SandboxPort.Mount::target).contains("/tmp/errorprone.jar", "/tmp/m2");
        assertThat(Files.exists(roots.get(0))).isFalse();
    }

    @Test
    void theJavacArgumentFileHasThePluginTheClasspathAndTheSources() throws Exception {
        var seen = new String[1];
        var capturing = new SandboxPort() {
            @Override
            public boolean available() {
                return true;
            }

            @Override
            public String state() {
                return "ok";
            }

            @Override
            public Result run(Command command) throws IOException {
                String line = String.join(" ", command.arguments());
                if (line.contains("build-classpath")) {
                    write(command.directory(), "target/reviewbot-classpath.txt", "/tmp/m2/a.jar");
                }
                if (line.contains("@target/")) {
                    seen[0] = Files.readString(command.directory().resolve("target/reviewbot-errorprone.args"));
                }
                return new Result(Outcome.COMPLETED, 0, "", Duration.ofSeconds(1));
            }
        };
        var onlyErrorProne = new ReviewConfig(EnumSet.of(ModalEnum.Tool.ERRORPRONE), List.of(), List.of());

        new BytecodeAnalysis(cloner, capturing, store, Clock.systemUTC(), settings(errorProneJar.toString()))
                .analyze(context(onlyErrorProne));

        assertThat(seen[0]).contains("-Xplugin:ErrorProne", "-processorpath\n/tmp/errorprone.jar", "-cp\n\"/tmp/m2/a.jar\"",
                "\"src/main/java/a/b/C.java\"");
    }

    @Test
    void withoutSandboxBothToolsAreSkipped() throws Exception {
        available = false;

        assertThat(analysis.analyze(context(ReviewConfig.defaults()))).isEmpty();
        assertThat(commands).isEmpty();
        assertThat(roots).isEmpty();
        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.SKIPPED);
        assertThat(run(ModalEnum.Tool.SPOTBUGS).errorMessage()).contains("bwrap absent");
    }

    @Test
    void aTimeoutIsRecorded() throws Exception {
        outcome = SandboxPort.Outcome.TIMEOUT;

        assertThat(analysis.analyze(context(ReviewConfig.defaults()))).isEmpty();
        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.TIMEOUT);
    }

    @Test
    void aMavenFailureWithoutReportFailsSpotbugsOnly() throws Exception {
        produceSpotbugs = false;
        mavenExit = 1;

        var found = analysis.analyze(context(ReviewConfig.defaults()));

        assertThat(run(ModalEnum.Tool.SPOTBUGS).status()).isEqualTo(ModalEnum.RunStatus.FAILED);
        assertThat(run(ModalEnum.Tool.SPOTBUGS).errorMessage()).contains("code 1").contains("BUILD FAILURE");
        assertThat(run(ModalEnum.Tool.ERRORPRONE).status()).isEqualTo(ModalEnum.RunStatus.OK);
        assertThat(found).extracting(f -> f.source()).containsOnly("ERRORPRONE");
    }

    @Test
    void aSuccessfulMavenWithoutReportIsSkipped() throws Exception {
        produceSpotbugs = false;

        analysis.analyze(context(ReviewConfig.defaults()));

        assertThat(run(ModalEnum.Tool.SPOTBUGS).status()).isEqualTo(ModalEnum.RunStatus.SKIPPED);
    }

    @Test
    void errorProneIsSkippedWithoutItsJar() throws Exception {
        var noJar = new BytecodeAnalysis(cloner, sandbox, store, Clock.systemUTC(), settings(""));

        noJar.analyze(context(ReviewConfig.defaults()));

        assertThat(run(ModalEnum.Tool.ERRORPRONE).status()).isEqualTo(ModalEnum.RunStatus.SKIPPED);
        assertThat(run(ModalEnum.Tool.ERRORPRONE).errorMessage()).contains("reviewbot.errorprone.jar");
        assertThat(commands).hasSize(1);
    }

    @Test
    void errorProneFailsWhenItsJarIsMissingOrTheClasspathCannotBeBuilt() throws Exception {
        var missing = new BytecodeAnalysis(cloner, sandbox, store, Clock.systemUTC(),
                settings(directory.resolve("absent.jar").toString()));
        missing.analyze(context(ReviewConfig.defaults()));
        assertThat(run(ModalEnum.Tool.ERRORPRONE).status()).isEqualTo(ModalEnum.RunStatus.FAILED);
        assertThat(run(ModalEnum.Tool.ERRORPRONE).errorMessage()).contains("introuvable");

        saved.clear();
        produceClasspath = false;
        analysis.analyze(context(ReviewConfig.defaults()));
        assertThat(run(ModalEnum.Tool.ERRORPRONE).status()).isEqualTo(ModalEnum.RunStatus.FAILED);
        assertThat(run(ModalEnum.Tool.ERRORPRONE).errorMessage()).contains("Classpath");
    }

    @Test
    void aJavacFailureWithoutRemarksFailsErrorProne() throws Exception {
        var failing = new BytecodeAnalysis(cloner, new SandboxPort() {
            @Override
            public boolean available() {
                return true;
            }

            @Override
            public String state() {
                return "ok";
            }

            @Override
            public Result run(Command command) throws IOException {
                if (String.join(" ", command.arguments()).contains("build-classpath")) {
                    write(command.directory(), "target/reviewbot-classpath.txt", "x");
                    return new Result(Outcome.COMPLETED, 0, "", Duration.ZERO);
                }
                return new Result(Outcome.COMPLETED, 2, "error: invalid flag", Duration.ZERO);
            }
        }, store, Clock.systemUTC(), settings(errorProneJar.toString()));
        var onlyErrorProne = new ReviewConfig(EnumSet.of(ModalEnum.Tool.ERRORPRONE), List.of(), List.of());

        failing.analyze(context(onlyErrorProne));

        assertThat(run(ModalEnum.Tool.ERRORPRONE).status()).isEqualTo(ModalEnum.RunStatus.FAILED);
        assertThat(run(ModalEnum.Tool.ERRORPRONE).errorMessage()).contains("invalid flag");
    }

    @Test
    void aCloneErrorFailsBothToolsButNotTheReview() throws Exception {
        cloneError = new IOException("git fetch a échoué");

        assertThat(analysis.analyze(context(ReviewConfig.defaults()))).isEmpty();
        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.FAILED);
    }

    @Test
    void onlyTheEnabledToolRuns() throws Exception {
        var onlySpotbugs = new ReviewConfig(EnumSet.of(ModalEnum.Tool.SPOTBUGS), List.of(), List.of());

        analysis.analyze(context(onlySpotbugs));

        assertThat(saved).extracting(AnalysisRun::tool).containsExactly(ModalEnum.Tool.SPOTBUGS);
        assertThat(commands).hasSize(1);
    }

    @Test
    void nothingRunsWithoutEnabledToolOrJavaFile() throws Exception {
        var none = new ReviewConfig(EnumSet.of(ModalEnum.Tool.PMD), List.of(), List.of());
        var docs = new Diffe(List.of(new FileDiff("README.md", "", ModalEnum.ChangeKind.MODIFIED, false,
                List.of(new Hunk(1, 1, List.of(1))))));

        assertThat(analysis.analyze(context(none))).isEmpty();
        assertThat(analysis.analyze(new ReviewContext(REVIEW, REPOSITORY, ReviewConfig.defaults(), docs))).isEmpty();
        assertThat(roots).isEmpty();
        assertThat(saved).isEmpty();
    }

    @Test
    void mavenAndJdkAreMountedWhenConfigured() throws Exception {
        var custom = new BytecodeAnalysis(cloner, sandbox, store, Clock.systemUTC(), new BytecodeAnalysis.Settings(
                "mvn", "/opt/maven", "/opt/jdk", Path.of("/home/x/.m2/repository"), "4.9.8.1",
                errorProneJar.toString(), Duration.ofMinutes(5)));

        custom.analyze(context(ReviewConfig.defaults()));

        assertThat(commands.get(0).arguments()).startsWith("env", "JAVA_HOME=/tmp/jdk", "/tmp/maven/bin/mvn");
        assertThat(commands.get(2).arguments().get(2)).isEqualTo("/tmp/jdk/bin/javac");
        assertThat(commands.get(0).mounts()).extracting(SandboxPort.Mount::target)
                .containsExactly("/tmp/jdk", "/tmp/maven", "/tmp/m2");
    }

    @Test
    void spotbugsCategoriesAreMapped() {
        assertThat(BytecodeAnalysis.spotbugsCategory("SECURITY")).isEqualTo(ModalEnum.Category.SECURITY);
        assertThat(BytecodeAnalysis.spotbugsCategory("MALICIOUS_CODE")).isEqualTo(ModalEnum.Category.SECURITY);
        assertThat(BytecodeAnalysis.spotbugsCategory("PERFORMANCE")).isEqualTo(ModalEnum.Category.CODE);
        assertThat(BytecodeAnalysis.spotbugsCategory("CORRECTNESS")).isEqualTo(ModalEnum.Category.BUG);
    }

    @Test
    void settingsRejectInvalidValues() {
        var repo = Path.of("/m2");
        var minute = Duration.ofMinutes(1);
        assertThatThrownBy(() -> new BytecodeAnalysis.Settings("", "", "", repo, "1", "", minute))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BytecodeAnalysis.Settings("mvn", "", "", repo, "1;x", "", minute))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BytecodeAnalysis.Settings("mvn", "", "", repo, "1", "", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new BytecodeAnalysis.Settings("mvn", null, null, repo, "1", null, minute).errorProneJar()).isEmpty();
    }
}

