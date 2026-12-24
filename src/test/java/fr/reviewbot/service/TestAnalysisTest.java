package fr.reviewbot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

class TestAnalysisTest {

    private static final Review REVIEW = new Review(7L, 1, "5", "t", "a", "s", "m", "abc123",
            ModalEnum.ReviewStatus.RUNNING, ModalEnum.Verdict.PENDING, 0, 0, 0, Unset.PERCENT, "", "", "",
            Unset.INSTANT, Unset.INSTANT, Unset.INSTANT);
    private static final Repository REPOSITORY =
            Repository.create(ModalEnum.Platform.GITHUB, "o/r", "https://github.com/o/r.git", "", "");
    private static final Diffe DIFF = new Diffe(List.of(
            new FileDiff("src/main/java/a/b/C.java", "", ModalEnum.ChangeKind.MODIFIED, false,
                    List.of(new Hunk(3, 4, List.of(3, 4, 5, 6)))),
            new FileDiff("src/test/java/a/b/CTest.java", "", ModalEnum.ChangeKind.MODIFIED, false,
                    List.of(new Hunk(10, 4, List.of(12))))));

    private final List<AnalysisRun> saved = new ArrayList<>();
    private final List<Path> roots = new ArrayList<>();
    private final List<SandboxPort.Command> commands = new ArrayList<>();
    private boolean available = true;
    private SandboxPort.Result result = new SandboxPort.Result(SandboxPort.Outcome.COMPLETED, 0, "", Duration.ofSeconds(1));
    private IOException cloneError;
    private boolean writeReports = true;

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
        Path root = Files.createTempDirectory("test-analysis-");
        roots.add(root);
        if (writeReports) {
            write(root, "src/test/java/a/b/CTest.java", "class CTest {}");
            write(root, "target/surefire-reports/TEST-a.b.CTest.xml", BuildReportsTest.SUREFIRE);
            write(root, "target/site/jacoco/jacoco.xml", BuildReportsTest.JACOCO);
        }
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
        public Result run(Command command) {
            commands.add(command);
            return result;
        }
    };

    private TestAnalysis analysis;

    private static void write(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @BeforeEach
    void create() {
        analysis = new TestAnalysis(cloner, sandbox, store, Clock.systemUTC(), settings("", ""));
    }

    private static TestAnalysis.Settings settings(String mavenHome, String javaHome) {
        return new TestAnalysis.Settings("mvn", mavenHome, javaHome, Path.of("/home/x/.m2/repository"), "0.8.14",
                Duration.ofMinutes(5));
    }

    private static ReviewContext context(ReviewConfig config, Diffe diff) {
        return new ReviewContext(REVIEW, REPOSITORY, config, diff);
    }

    private AnalysisRun run(ModalEnum.Tool tool) {
        return saved.stream().filter(r -> r.tool() == tool).findFirst().orElseThrow();
    }

    @Test
    void failingTestsAndUncoveredLinesBecomeFindings() throws Exception {
        var found = analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        assertThat(found).hasSize(3);
        var test = found.stream().filter(f -> f.source().equals("JUNIT")).toList();
        assertThat(test).hasSize(2);
        assertThat(test.getFirst().category()).isEqualTo(ModalEnum.Category.BUG);
        assertThat(test.getFirst().severity()).isEqualTo(ModalEnum.Severity.BLOCKING);
        assertThat(test.getFirst().filePath()).isEqualTo("src/test/java/a/b/CTest.java");
        assertThat(test.getFirst().lineStart()).isEqualTo(12);
        assertThat(test.getFirst().inDiff()).isTrue();
        assertThat(test.get(1).inDiff()).isFalse();
        var coverage = found.stream().filter(f -> f.source().equals("JACOCO")).findFirst().orElseThrow();
        assertThat(coverage.category()).isEqualTo(ModalEnum.Category.COVERAGE);
        assertThat(coverage.filePath()).isEqualTo("src/main/java/a/b/C.java");
        assertThat(coverage.lineStart()).isEqualTo(4);
        assertThat(coverage.inDiff()).isTrue();
        assertThat(found).extracting(Finding::fingerprint).doesNotHaveDuplicates();
    }

    @Test
    void eachToolLeavesARunAndItsFindingsPointToIt() throws Exception {
        var found = analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        assertThat(saved).hasSize(2);
        assertThat(run(ModalEnum.Tool.JUNIT).status()).isEqualTo(ModalEnum.RunStatus.OK);
        assertThat(run(ModalEnum.Tool.JUNIT).findingsCount()).isEqualTo(2);
        assertThat(run(ModalEnum.Tool.JACOCO).findingsCount()).isEqualTo(1);
        assertThat(run(ModalEnum.Tool.JUNIT).reviewId()).isEqualTo(7);
        for (var finding : found) {
            long expected = run(ModalEnum.Tool.valueOf(finding.source())).id();
            assertThat(finding.analysisRunId()).isEqualTo(expected);
        }
    }

    @Test
    void theCheckoutIsDeletedAfterTheRun() throws Exception {
        analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        assertThat(roots).hasSize(1);
        assertThat(Files.exists(roots.getFirst())).isFalse();
    }

    @Test
    void mavenRunsInTheSandboxOnTheCloneWithAWritableDirectoryAndTheLocalRepository() throws Exception {
        analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        var command = commands.getFirst();
        assertThat(command.directory()).isEqualTo(roots.getFirst());
        assertThat(command.writable()).isTrue();
        assertThat(command.timeout()).isEqualTo(Duration.ofMinutes(5));
        assertThat(command.arguments()).startsWith("mvn", "-o").contains("-Dmaven.repo.local=/tmp/m2", "test",
                "org.jacoco:jacoco-maven-plugin:0.8.14:prepare-agent", "org.jacoco:jacoco-maven-plugin:0.8.14:report");
        assertThat(command.mounts()).extracting(SandboxPort.Mount::target).containsExactly("/tmp/m2");
    }

    @Test
    void mavenHomeAndJavaHomeAreMountedWhenConfigured() throws Exception {
        var custom = new TestAnalysis(cloner, sandbox, store, Clock.systemUTC(), settings("/opt/maven", "/opt/jdk"));

        custom.analyze(context(ReviewConfig.defaults(), DIFF));

        var command = commands.getFirst();
        assertThat(command.arguments()).startsWith("env", "JAVA_HOME=/tmp/jdk", "/tmp/maven/bin/mvn");
        assertThat(command.mounts()).extracting(SandboxPort.Mount::target)
                .containsExactly("/tmp/jdk", "/tmp/maven", "/tmp/m2");
    }

    @Test
    void withoutSandboxNothingIsClonedOrRunAndBothToolsAreSkipped() throws Exception {
        available = false;

        var found = analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        assertThat(found).isEmpty();
        assertThat(roots).isEmpty();
        assertThat(commands).isEmpty();
        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.SKIPPED);
        assertThat(run(ModalEnum.Tool.JUNIT).errorMessage()).contains("Sandbox indisponible").contains("bwrap absent");
    }

    @Test
    void aTimeoutIsRecordedForBothToolsWithoutFindings() throws Exception {
        result = new SandboxPort.Result(SandboxPort.Outcome.TIMEOUT, -1, "partial", Duration.ofMinutes(5));

        var found = analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        assertThat(found).isEmpty();
        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.TIMEOUT);
        assertThat(saved.getFirst().errorMessage()).contains("300 s");
    }

    @Test
    void aBuildThatFailsWithoutReportsIsFailedWithTheEndOfItsOutput() throws Exception {
        writeReports = false;
        result = new SandboxPort.Result(SandboxPort.Outcome.COMPLETED, 1, "x".repeat(5000) + "COMPILATION ERROR",
                Duration.ofSeconds(3));

        var found = analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        assertThat(found).isEmpty();
        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.FAILED);
        assertThat(saved.getFirst().errorMessage()).contains("code 1").contains("COMPILATION ERROR");
        assertThat(saved.getFirst().errorMessage().length()).isLessThan(1700);
    }

    @Test
    void aSuccessfulBuildWithoutReportsIsSkipped() throws Exception {
        writeReports = false;

        analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.SKIPPED);
        assertThat(run(ModalEnum.Tool.JUNIT).errorMessage()).contains("Aucun test");
        assertThat(run(ModalEnum.Tool.JACOCO).errorMessage()).contains("couverture");
    }

    @Test
    void aCloneErrorFailsTheToolsButNotTheReview() throws Exception {
        cloneError = new IOException("git fetch a échoué");

        var found = analysis.analyze(context(ReviewConfig.defaults(), DIFF));

        assertThat(found).isEmpty();
        assertThat(saved).extracting(AnalysisRun::status).containsOnly(ModalEnum.RunStatus.FAILED);
        assertThat(saved.getFirst().errorMessage()).isEqualTo("git fetch a échoué");
    }

    @Test
    void onlyTheEnabledToolsAreRecorded() throws Exception {
        var onlyTests = new ReviewConfig(EnumSet.of(ModalEnum.Tool.JUNIT), List.of(), List.of());

        var found = analysis.analyze(context(onlyTests, DIFF));

        assertThat(saved).extracting(AnalysisRun::tool).containsExactly(ModalEnum.Tool.JUNIT);
        assertThat(found).extracting(Finding::source).containsOnly("JUNIT");
    }

    @Test
    void noToolEnabledMeansNoCloneAndNoRun() throws Exception {
        var none = new ReviewConfig(EnumSet.of(ModalEnum.Tool.PMD), List.of(), List.of());

        assertThat(analysis.analyze(context(none, DIFF))).isEmpty();
        assertThat(roots).isEmpty();
        assertThat(saved).isEmpty();
    }

    @Test
    void aPullRequestWithoutJavaFilesIsNotBuilt() throws Exception {
        var docs = new Diffe(List.of(new FileDiff("README.md", "", ModalEnum.ChangeKind.MODIFIED, false,
                List.of(new Hunk(1, 1, List.of(1))))));

        assertThat(analysis.analyze(context(ReviewConfig.defaults(), docs))).isEmpty();
        assertThat(roots).isEmpty();
        assertThat(saved).isEmpty();
    }

    @Test
    void settingsRejectInvalidValues() {
        var repo = Path.of("/m2");
        var minute = Duration.ofMinutes(1);
        assertThatThrownBy(() -> new TestAnalysis.Settings(" ", "", "", repo, "1.0", minute))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TestAnalysis.Settings("mvn", "", "", repo, "1.0;rm", minute))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TestAnalysis.Settings("mvn", "", "", repo, "1.0", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new TestAnalysis.Settings("mvn", null, null, repo, "1.0", minute).mavenHome()).isEmpty();
    }
}
