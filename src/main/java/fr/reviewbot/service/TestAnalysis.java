package fr.reviewbot.service;

import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.AnalysisRun;
import fr.reviewbot.domain.model.Finding;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Unset;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Lance les tests de la PR (JUnit) et mesure la couverture (JaCoCo) : un seul {@code mvn test}, dans le sandbox,
 * sur un clone du commit de la PR. Le code de la PR n'est jamais exécuté hors du sandbox : s'il n'est pas disponible,
 * les deux outils sont notés « SKIPPED ».
 *
 * <p>Chaque outil actif laisse une ligne {@code analysis_run} (OK, FAILED, SKIPPED ou TIMEOUT) et ses findings y
 * sont rattachés.
 */
public final class TestAnalysis implements ReviewAnalysis {

    private static final List<ModalEnum.Tool> TOOLS = List.of(ModalEnum.Tool.JUNIT, ModalEnum.Tool.JACOCO);
    private static final int MAX_MESSAGE = 1500;
    private static final int MAX_TITLE = 120;
    private static final int MAX_LISTED_LINES = 30;
    private static final String M2_TARGET = "/tmp/m2";
    private static final String MAVEN_TARGET = "/tmp/maven";
    private static final String JDK_TARGET = "/tmp/jdk";

    /**
     * Réglages.
     *
     * @param maven           programme Maven (dans le sandbox), par exemple {@code mvn}
     * @param mavenHome       dossier d'installation de Maven à monter dans le sandbox, "" si {@code maven} y est déjà
     * @param javaHome        dossier du JDK à monter dans le sandbox, "" si le JDK du système suffit
     * @param localRepository dépôt Maven local, monté en lecture seule : le sandbox n'a pas de réseau
     * @param jacocoVersion   version du plugin JaCoCo, déjà présente dans le dépôt local
     * @param timeout         durée maximale de l'exécution de Maven
     */
    public record Settings(String maven, String mavenHome, String javaHome, Path localRepository,
                           String jacocoVersion, Duration timeout) {

        public Settings {
            if (maven == null || maven.isBlank()) {
                throw new IllegalArgumentException("maven est obligatoire");
            }
            mavenHome = mavenHome == null ? "" : mavenHome.strip();
            javaHome = javaHome == null ? "" : javaHome.strip();
            Objects.requireNonNull(localRepository, "localRepository");
            if (jacocoVersion == null || !jacocoVersion.matches("[0-9A-Za-z.\\-]+")) {
                throw new IllegalArgumentException("jacocoVersion invalide : " + jacocoVersion);
            }
            Objects.requireNonNull(timeout, "timeout");
            if (timeout.isZero() || timeout.isNegative()) {
                throw new IllegalArgumentException("timeout doit être positif");
            }
        }
    }

    /** Ce qu'un outil a donné : son état, un message éventuel et ses findings (sans identifiant de run). */
    private record ToolOutcome(ModalEnum.RunStatus status, String message, List<Finding> findings) {

        static ToolOutcome of(ModalEnum.RunStatus status, String message) {
            return new ToolOutcome(status, message, List.of());
        }
    }

    private record Outcomes(ToolOutcome tests, ToolOutcome coverage) {

        static Outcomes both(ModalEnum.RunStatus status, String message) {
            return new Outcomes(ToolOutcome.of(status, message), ToolOutcome.of(status, message));
        }

        ToolOutcome of(ModalEnum.Tool tool) {
            return tool == ModalEnum.Tool.JUNIT ? tests : coverage;
        }
    }

    private final RepositoryCloner cloner;
    private final SandboxPort sandbox;
    private final AnalysisRunStore runs;
    private final Clock clock;
    private final Settings settings;

    public TestAnalysis(RepositoryCloner cloner, SandboxPort sandbox, AnalysisRunStore runs, Clock clock,
                        Settings settings) {
        this.cloner = Objects.requireNonNull(cloner, "cloner");
        this.sandbox = Objects.requireNonNull(sandbox, "sandbox");
        this.runs = Objects.requireNonNull(runs, "runs");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public List<Finding> analyze(ReviewContext context) throws IOException, InterruptedException, SQLException {
        var wanted = TOOLS.stream().filter(context.config()::isEnabled).toList();
        if (wanted.isEmpty() || context.diff().analyzableJavaFiles().isEmpty()) {
            return List.of();
        }
        Instant start = clock.instant();
        Outcomes outcomes = sandbox.available() ? execute(context) : Outcomes.both(ModalEnum.RunStatus.SKIPPED,
                "Sandbox indisponible, les tests ne sont pas lancés : " + sandbox.state());
        return saveRuns(context, wanted, outcomes, start);
    }

    /** Clone, lance Maven puis lit les rapports. Une erreur d'entrées-sorties devient l'état FAILED des outils. */
    private Outcomes execute(ReviewContext context) throws InterruptedException {
        try (Checkout checkout = cloner.checkout(context.access(), context.repository().cloneUrl(),
                context.review().headCommitSha())) {
            var result = sandbox.run(command(checkout.root()));
            return evaluate(context, checkout.root(), result);
        } catch (IOException e) {
            String text = e.getMessage();
            return Outcomes.both(ModalEnum.RunStatus.FAILED,
                    cut(text == null || text.isBlank() ? e.getClass().getSimpleName() : text));
        }
    }

    SandboxPort.Command command(Path root) {
        List<SandboxPort.Mount> mounts = new ArrayList<>();
        List<String> arguments = new ArrayList<>();
        String maven = settings.maven();
        if (!settings.javaHome().isEmpty()) {
            mounts.add(new SandboxPort.Mount(Path.of(settings.javaHome()), JDK_TARGET));
            arguments.addAll(List.of("env", "JAVA_HOME=" + JDK_TARGET));
        }
        if (!settings.mavenHome().isEmpty()) {
            mounts.add(new SandboxPort.Mount(Path.of(settings.mavenHome()), MAVEN_TARGET));
            maven = MAVEN_TARGET + "/bin/mvn";
        }
        mounts.add(new SandboxPort.Mount(settings.localRepository(), M2_TARGET));
        String jacoco = "org.jacoco:jacoco-maven-plugin:" + settings.jacocoVersion();
        arguments.addAll(List.of(maven, "-o", "-B", "-q", "-ntp", "-Dmaven.repo.local=" + M2_TARGET,
                "-Dmaven.test.failure.ignore=true", jacoco + ":prepare-agent", "test", jacoco + ":report"));
        return new SandboxPort.Command(root, arguments, settings.timeout(), true, mounts);
    }

    private Outcomes evaluate(ReviewContext context, Path root, SandboxPort.Result result) throws IOException {
        if (result.outcome() == SandboxPort.Outcome.TIMEOUT) {
            return Outcomes.both(ModalEnum.RunStatus.TIMEOUT,
                    "Délai dépassé (" + settings.timeout().toSeconds() + " s)");
        }
        String buildError = result.exitCode() == 0 ? ""
                : "Maven a échoué (code " + result.exitCode() + ") : " + cut(tail(result.output()));
        var tests = BuildReports.readTests(root);
        var coverage = BuildReports.readCoverage(root);
        return new Outcomes(
                tests.map(report -> testOutcome(context, root, report))
                        .orElseGet(() -> missing(buildError, "Aucun test exécuté")),
                coverage.map(report -> coverageOutcome(context, report))
                        .orElseGet(() -> missing(buildError, "Aucune donnée de couverture (pas de tests ?)")));
    }

    private static ToolOutcome missing(String buildError, String noReport) {
        return buildError.isEmpty()
                ? ToolOutcome.of(ModalEnum.RunStatus.SKIPPED, noReport)
                : ToolOutcome.of(ModalEnum.RunStatus.FAILED, buildError);
    }

    private ToolOutcome testOutcome(ReviewContext context, Path root, BuildReports.TestReport report) {
        List<Finding> findings = new ArrayList<>();
        for (var failure : report.failures()) {
            findings.add(testFinding(context, root, failure));
        }
        String summary = report.executed() + " tests exécutés, " + report.failures().size() + " en échec";
        return new ToolOutcome(ModalEnum.RunStatus.OK, summary, findings);
    }

    private Finding testFinding(ReviewContext context, Path root, BuildReports.TestFailure failure) {
        String outer = failure.className().split("\\$", 2)[0];
        String path = testSource(root, outer).orElse("");
        int line = path.isEmpty() ? Unset.NUMBER : failingLine(failure.details(), outer);
        boolean inDiff = !path.isEmpty() && line > 0 && context.diff().isChanged(path, line);
        String title = cut(failure.className().substring(failure.className().lastIndexOf('.') + 1) + "."
                + failure.testName() + " échoue", MAX_TITLE);
        String message = failure.message().isBlank() ? failure.type() : failure.message();
        String details = cut(message + (failure.details().isBlank() ? "" : "\n" + failure.details()), MAX_MESSAGE);
        String key = "JUNIT|" + failure.className() + "|" + failure.testName();
        return new Finding(Unset.ID, context.review().id(), Unset.ID, Unset.ID, ModalEnum.Tool.JUNIT.name(),
                failure.type().isBlank() ? "test-failure" : failure.type(), ModalEnum.Category.BUG,
                ModalEnum.Severity.BLOCKING, path, line, line, title, details, "", inDiff, fingerprint(key),
                Unset.INSTANT);
    }

    private static int failingLine(String details, String outerClass) {
        String simple = outerClass.substring(outerClass.lastIndexOf('.') + 1);
        Matcher matcher = Pattern.compile("\\(" + Pattern.quote(simple) + "\\.java:(\\d+)\\)").matcher(details);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : Unset.NUMBER;
    }

    private static Optional<String> testSource(Path root, String className) {
        String suffix = "/" + className.replace('.', '/') + ".java";
        try (Stream<Path> paths = Files.walk(root, 12)) {
            return paths.map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .filter(relative -> ("/" + relative).endsWith(suffix) && relative.contains("src/test/"))
                    .findFirst();
        } catch (IOException | UncheckedIOException e) {
            return Optional.empty();
        }
    }

    private ToolOutcome coverageOutcome(ReviewContext context, BuildReports.CoverageReport report) {
        List<Finding> findings = new ArrayList<>();
        int added = 0;
        int uncoveredAdded = 0;
        for (var file : context.diff().analyzableJavaFiles()) {
            if (file.path().contains("src/test/")) {
                continue;
            }
            var coverage = report.forFile(file.path());
            if (coverage.isEmpty()) {
                continue;
            }
            var executableAdded = file.addedLines().stream().filter(coverage.get()::isExecutable).toList();
            var missed = executableAdded.stream().filter(coverage.get().uncovered()::contains).toList();
            added += executableAdded.size();
            uncoveredAdded += missed.size();
            if (!missed.isEmpty()) {
                findings.add(coverageFinding(context, file.path(), executableAdded.size(), missed));
            }
        }
        String summary = added == 0 ? "Aucune ligne exécutable ajoutée"
                : String.format(Locale.ROOT, "%d lignes ajoutées exécutables, %d non couvertes (%.0f %% couvertes)",
                added, uncoveredAdded, 100.0 * (added - uncoveredAdded) / added);
        return new ToolOutcome(ModalEnum.RunStatus.OK, summary, findings);
    }

    private Finding coverageFinding(ReviewContext context, String path, int executable, List<Integer> missed) {
        int percent = 100 * (executable - missed.size()) / executable;
        String listed = missed.stream().limit(MAX_LISTED_LINES).map(String::valueOf).collect(Collectors.joining(", "))
                + (missed.size() > MAX_LISTED_LINES ? ", …" : "");
        String title = missed.size() + " ligne(s) ajoutée(s) sans test (" + percent + " % couvertes)";
        String message = "Lignes ajoutées jamais exécutées par les tests : " + listed + ".";
        return new Finding(Unset.ID, context.review().id(), Unset.ID, Unset.ID, ModalEnum.Tool.JACOCO.name(),
                "uncovered-lines", ModalEnum.Category.COVERAGE, ModalEnum.Severity.MINOR, path, missed.get(0),
                missed.get(missed.size() - 1), title, message, "Ajouter un test qui exécute ces lignes.", true,
                fingerprint("JACOCO|" + path), Unset.INSTANT);
    }

    /** Enregistre un AnalysisRun par outil et rattache les findings au run de leur outil. */
    private List<Finding> saveRuns(ReviewContext context, List<ModalEnum.Tool> wanted, Outcomes outcomes, Instant start)
            throws SQLException {
        Instant end = clock.instant();
        int millis = (int) Math.min(Integer.MAX_VALUE, Duration.between(start, end).toMillis());
        long reviewId = context.review().id();
        List<Finding> all = new ArrayList<>();
        for (var tool : wanted) {
            var outcome = outcomes.of(tool);
            var run = new AnalysisRun(Unset.ID, reviewId, tool, outcome.status(), outcome.findings().size(), millis,
                    outcome.message(), start, end);
            long runId = runs.save(run).id();
            outcome.findings().forEach(f -> all.add(withRun(f, runId)));
        }
        return all;
    }

    private static Finding withRun(Finding f, long runId) {
        return new Finding(f.id(), f.reviewId(), runId, f.mergedIntoId(), f.source(), f.ruleId(), f.category(),
                f.severity(), f.filePath(), f.lineStart(), f.lineEnd(), f.title(), f.message(), f.suggestion(),
                f.inDiff(), f.fingerprint(), f.createdAt());
    }

    private static String fingerprint(String key) {
        return UUID.nameUUIDFromBytes(key.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String tail(String output) {
        String stripped = output.strip();
        return stripped.length() <= MAX_MESSAGE ? stripped : stripped.substring(stripped.length() - MAX_MESSAGE);
    }

    private static String cut(String text) {
        return cut(text, MAX_MESSAGE);
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}


