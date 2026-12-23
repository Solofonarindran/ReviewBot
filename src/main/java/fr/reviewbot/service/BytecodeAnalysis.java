package fr.reviewbot.service;

import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.*;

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
import java.util.stream.Stream;

/**
 * SpotBugs et Error Prone : les deux outils ont besoin de compiler le projet, donc comme {@link TestAnalysis} ils
 * tournent dans le sandbox, sur un clone du commit de la PR.
 *
 * <ul>
 *   <li>SpotBugs : {@code mvn spotbugs:spotbugs} puis lecture de {@code target/spotbugsXml.xml} ;</li>
 *   <li>Error Prone : {@code mvn dependency:build-classpath} puis {@code javac -Xplugin:ErrorProne} avec le jar
 *       Error Prone fourni par l'administrateur.</li>
 * </ul>
 *
 * Seules les remarques sur des lignes ajoutées ou modifiées par la PR sont gardées.
 */
public final class BytecodeAnalysis implements ReviewAnalysis {

    private static final List<ModalEnum.Tool> TOOLS = List.of(ModalEnum.Tool.SPOTBUGS, ModalEnum.Tool.ERRORPRONE);
    private static final int MAX_MESSAGE = 1500;
    private static final int MAX_TITLE = 120;
    private static final String M2_TARGET = "/tmp/m2";
    private static final String MAVEN_TARGET = "/tmp/maven";
    private static final String JDK_TARGET = "/tmp/jdk";
    private static final String ERRORPRONE_TARGET = "/tmp/errorprone.jar";
    private static final String CLASSPATH_FILE = "target/reviewbot-classpath.txt";
    private static final String ARGUMENTS_FILE = "target/reviewbot-errorprone.args";
    private static final List<String> JAVAC_EXPORTS = List.of(
            "--add-exports=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.model=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED",
            "--add-exports=jdk.compiler/com.sun.tools.javac.comp=ALL-UNNAMED",
            "--add-opens=jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED",
            "--add-opens=jdk.compiler/com.sun.tools.javac.comp=ALL-UNNAMED");

    /**
     * Réglages.
     *
     * @param maven           programme Maven (dans le sandbox)
     * @param mavenHome       dossier d'installation de Maven à monter, "" si {@code maven} y est déjà
     * @param javaHome        dossier du JDK à monter, "" si le JDK du système suffit
     * @param localRepository dépôt Maven local (lecture seule), qui doit déjà contenir les plugins
     * @param spotbugsVersion version du plugin SpotBugs, déjà présente dans le dépôt local
     * @param errorProneJar   jar « with-dependencies » d'Error Prone, "" pour désactiver Error Prone
     * @param timeout         durée maximale de chaque commande
     */
    public record Settings(String maven, String mavenHome, String javaHome, Path localRepository,
                           String spotbugsVersion, String errorProneJar, Duration timeout) {

        public Settings {
            if (maven == null || maven.isBlank()) {
                throw new IllegalArgumentException("maven est obligatoire");
            }
            mavenHome = mavenHome == null ? "" : mavenHome.strip();
            javaHome = javaHome == null ? "" : javaHome.strip();
            errorProneJar = errorProneJar == null ? "" : errorProneJar.strip();
            Objects.requireNonNull(localRepository, "localRepository");
            if (spotbugsVersion == null || !spotbugsVersion.matches("[0-9A-Za-z.\\-]+")) {
                throw new IllegalArgumentException("spotbugsVersion invalide : " + spotbugsVersion);
            }
            Objects.requireNonNull(timeout, "timeout");
            if (timeout.isZero() || timeout.isNegative()) {
                throw new IllegalArgumentException("timeout doit être positif");
            }
        }
    }

    private record ToolOutcome(ModalEnum.RunStatus status, String message, List<Finding> findings) {

        static ToolOutcome of(ModalEnum.RunStatus status, String message) {
            return new ToolOutcome(status, message, List.of());
        }
    }

    private record Outcomes(ToolOutcome spotbugs, ToolOutcome errorProne) {

        static Outcomes both(ModalEnum.RunStatus status, String message) {
            return new Outcomes(ToolOutcome.of(status, message), ToolOutcome.of(status, message));
        }

        ToolOutcome of(ModalEnum.Tool tool) {
            return tool == ModalEnum.Tool.SPOTBUGS ? spotbugs : errorProne;
        }
    }

    private final RepositoryCloner cloner;
    private final SandboxPort sandbox;
    private final AnalysisRunStore runs;
    private final Clock clock;
    private final Settings settings;

    public BytecodeAnalysis(RepositoryCloner cloner, SandboxPort sandbox, AnalysisRunStore runs, Clock clock,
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
        Outcomes outcomes = sandbox.available() ? execute(context, wanted) : Outcomes.both(ModalEnum.RunStatus.SKIPPED,
                "Sandbox indisponible, l'analyse du code compilé n'est pas lancée : " + sandbox.state());
        return saveRuns(context, wanted, outcomes, start);
    }

    private Outcomes execute(ReviewContext context, List<ModalEnum.Tool> wanted) throws InterruptedException {
        try (Checkout checkout = cloner.checkout(context.access(), context.repository().cloneUrl(),
                context.review().headCommitSha())) {
            Path root = checkout.root();
            var spotbugs = wanted.contains(ModalEnum.Tool.SPOTBUGS) ? spotbugs(context, root)
                    : ToolOutcome.of(ModalEnum.RunStatus.SKIPPED, "Désactivé");
            var errorProne = wanted.contains(ModalEnum.Tool.ERRORPRONE) ? errorProne(context, root)
                    : ToolOutcome.of(ModalEnum.RunStatus.SKIPPED, "Désactivé");
            return new Outcomes(spotbugs, errorProne);
        } catch (IOException e) {
            String text = e.getMessage();
            return Outcomes.both(ModalEnum.RunStatus.FAILED,
                    cut(text == null || text.isBlank() ? e.getClass().getSimpleName() : text));
        }
    }

    // ---------------------------------------------------------------- SpotBugs

    private ToolOutcome spotbugs(ReviewContext context, Path root) throws IOException, InterruptedException {
        var result = sandbox.run(spotbugsCommand(root));
        if (result.outcome() == SandboxPort.Outcome.TIMEOUT) {
            return timeout();
        }
        var bugs = BuildReports.readBugs(root);
        if (bugs.isEmpty()) {
            return missing(result, "SpotBugs n'a produit aucun rapport");
        }
        List<Finding> findings = new ArrayList<>();
        for (var bug : bugs.get()) {
            context.diff().analyzableJavaFiles().stream()
                    .filter(file -> bug.isIn(file.path()) && file.addsLine(bug.line()))
                    .findFirst()
                    .ifPresent(file -> findings.add(spotbugsFinding(context, file, bug)));
        }
        return new ToolOutcome(ModalEnum.RunStatus.OK, bugs.get().size() + " défauts dans le projet, "
                + findings.size() + " sur des lignes de la PR", findings);
    }

    SandboxPort.Command spotbugsCommand(Path root) {
        var mounts = baseMounts();
        List<String> arguments = new ArrayList<>(javaPrefix());
        arguments.addAll(List.of(mavenProgram(), "-o", "-B", "-q", "-ntp", "-Dmaven.repo.local=" + M2_TARGET,
                "-DskipTests", "-Dspotbugs.failOnError=false", "-Dspotbugs.xmlOutput=true",
                "com.github.spotbugs:spotbugs-maven-plugin:" + settings.spotbugsVersion() + ":spotbugs"));
        return new SandboxPort.Command(root, arguments, settings.timeout(), true, mounts);
    }

    private static Finding spotbugsFinding(ReviewContext context, FileDiff file, BuildReports.Bug bug) {
        var severity = switch (bug.priority()) {
            case 1 -> ModalEnum.Severity.MAJOR;
            case 2 -> ModalEnum.Severity.MINOR;
            default -> ModalEnum.Severity.INFO;
        };
        String key = "SPOTBUGS|" + file.path() + "|" + bug.line() + "|" + bug.type();
        return new Finding(Unset.ID, context.review().id(), Unset.ID, Unset.ID, ModalEnum.Tool.SPOTBUGS.name(),
                bug.type(), spotbugsCategory(bug.category()), severity, file.path(), bug.line(), bug.line(),
                cut(bug.message().isBlank() ? bug.type() : bug.message(), MAX_TITLE), cut(bug.message(), MAX_MESSAGE),
                "", true, fingerprint(key), Unset.INSTANT);
    }

    static ModalEnum.Category spotbugsCategory(String category) {
        return switch (category) {
            case "SECURITY", "MALICIOUS_CODE" -> ModalEnum.Category.SECURITY;
            case "STYLE", "BAD_PRACTICE", "I18N", "PERFORMANCE", "EXPERIMENTAL" -> ModalEnum.Category.CODE;
            default -> ModalEnum.Category.BUG;
        };
    }

    // ------------------------------------------------------------- Error Prone

    private ToolOutcome errorProne(ReviewContext context, Path root) throws IOException, InterruptedException {
        if (settings.errorProneJar().isEmpty()) {
            return ToolOutcome.of(ModalEnum.RunStatus.SKIPPED,
                    "Jar Error Prone non configuré (reviewbot.errorprone.jar)");
        }
        if (!Files.isRegularFile(Path.of(settings.errorProneJar()))) {
            return ToolOutcome.of(ModalEnum.RunStatus.FAILED,
                    "Jar Error Prone introuvable : " + settings.errorProneJar());
        }
        var classpath = sandbox.run(classpathCommand(root));
        if (classpath.outcome() == SandboxPort.Outcome.TIMEOUT) {
            return timeout();
        }
        if (!classpath.succeeded() || !Files.isRegularFile(root.resolve(CLASSPATH_FILE))) {
            return ToolOutcome.of(ModalEnum.RunStatus.FAILED,
                    "Classpath du projet introuvable : " + cut(tail(classpath.output())));
        }
        var sources = javaSources(root);
        if (sources.isEmpty()) {
            return ToolOutcome.of(ModalEnum.RunStatus.SKIPPED, "Aucun fichier source (src/main/java)");
        }
        Files.writeString(root.resolve(ARGUMENTS_FILE), javacArguments(root, sources), StandardCharsets.UTF_8);
        var result = sandbox.run(errorProneCommand(root));
        if (result.outcome() == SandboxPort.Outcome.TIMEOUT) {
            return timeout();
        }
        var warnings = BuildReports.parseJavac(result.output());
        if (warnings.isEmpty() && result.exitCode() != 0) {
            return ToolOutcome.of(ModalEnum.RunStatus.FAILED,
                    "javac a échoué (code " + result.exitCode() + ") : " + cut(tail(result.output())));
        }
        List<Finding> findings = new ArrayList<>();
        for (var warning : warnings) {
            context.diff().analyzableJavaFiles().stream()
                    .filter(file -> file.path().equals(warning.path()) && file.addsLine(warning.line()))
                    .findFirst()
                    .ifPresent(file -> findings.add(errorProneFinding(context, file, warning)));
        }
        return new ToolOutcome(ModalEnum.RunStatus.OK, warnings.size() + " remarques dans le projet, "
                + findings.size() + " sur des lignes de la PR", findings);
    }

    SandboxPort.Command classpathCommand(Path root) {
        List<String> arguments = new ArrayList<>(javaPrefix());
        arguments.addAll(List.of(mavenProgram(), "-o", "-B", "-q", "-ntp", "-Dmaven.repo.local=" + M2_TARGET,
                "dependency:build-classpath", "-Dmdep.outputFile=" + CLASSPATH_FILE));
        return new SandboxPort.Command(root, arguments, settings.timeout(), true, baseMounts());
    }

    SandboxPort.Command errorProneCommand(Path root) {
        var mounts = baseMounts();
        mounts.add(new SandboxPort.Mount(Path.of(settings.errorProneJar()), ERRORPRONE_TARGET));
        List<String> arguments = new ArrayList<>(javaPrefix());
        arguments.add(settings.javaHome().isEmpty() ? "javac" : JDK_TARGET + "/bin/javac");
        JAVAC_EXPORTS.forEach(option -> arguments.add("-J" + option));
        arguments.add("@" + ARGUMENTS_FILE);
        return new SandboxPort.Command(root, arguments, settings.timeout(), true, mounts);
    }

    private String javacArguments(Path root, List<String> sources) throws IOException {
        String classpath = Files.readString(root.resolve(CLASSPATH_FILE), StandardCharsets.UTF_8).strip();
        List<String> lines = new ArrayList<>(List.of("-XDcompilePolicy=simple", "--should-stop=ifError=FLOW",
                "-proc:none", "-processorpath", ERRORPRONE_TARGET, "-Xplugin:ErrorProne", "-d", "target/ep-classes",
                "-cp", quote(classpath)));
        sources.forEach(source -> lines.add(quote(source)));
        return String.join("\n", lines) + "\n";
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static List<String> javaSources(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root, 14)) {
            return paths.filter(path -> path.toString().endsWith(".java"))
                    .map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .filter(relative -> relative.contains("src/main/java/") && !relative.contains("/target/")
                            && !relative.startsWith("target/"))
                    .filter(relative -> Files.isRegularFile(root.resolve(relative), java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    .sorted()
                    .toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private static Finding errorProneFinding(ReviewContext context, FileDiff file, BuildReports.CompilerWarning w) {
        var severity = w.error() ? ModalEnum.Severity.MAJOR : ModalEnum.Severity.MINOR;
        String key = "ERRORPRONE|" + file.path() + "|" + w.line() + "|" + w.rule();
        return new Finding(Unset.ID, context.review().id(), Unset.ID, Unset.ID, ModalEnum.Tool.ERRORPRONE.name(),
                w.rule(), ModalEnum.Category.BUG, severity, file.path(), w.line(), w.line(),
                cut("[" + w.rule() + "] " + w.message(), MAX_TITLE), cut(w.message(), MAX_MESSAGE), "", true,
                fingerprint(key), Unset.INSTANT);
    }

    // ------------------------------------------------------------------ commun

    private List<SandboxPort.Mount> baseMounts() {
        List<SandboxPort.Mount> mounts = new ArrayList<>();
        if (!settings.javaHome().isEmpty()) {
            mounts.add(new SandboxPort.Mount(Path.of(settings.javaHome()), JDK_TARGET));
        }
        if (!settings.mavenHome().isEmpty()) {
            mounts.add(new SandboxPort.Mount(Path.of(settings.mavenHome()), MAVEN_TARGET));
        }
        mounts.add(new SandboxPort.Mount(settings.localRepository(), M2_TARGET));
        return mounts;
    }

    private List<String> javaPrefix() {
        return settings.javaHome().isEmpty() ? List.of() : List.of("env", "JAVA_HOME=" + JDK_TARGET);
    }

    private String mavenProgram() {
        return settings.mavenHome().isEmpty() ? settings.maven() : MAVEN_TARGET + "/bin/mvn";
    }

    private ToolOutcome timeout() {
        return ToolOutcome.of(ModalEnum.RunStatus.TIMEOUT, "Délai dépassé (" + settings.timeout().toSeconds() + " s)");
    }

    private static ToolOutcome missing(SandboxPort.Result result, String noReport) {
        return result.exitCode() == 0 ? ToolOutcome.of(ModalEnum.RunStatus.SKIPPED, noReport)
                : ToolOutcome.of(ModalEnum.RunStatus.FAILED,
                "Maven a échoué (code " + result.exitCode() + ") : " + cut(tail(result.output())));
    }

    private List<Finding> saveRuns(ReviewContext context, List<ModalEnum.Tool> wanted, Outcomes outcomes, Instant start)
            throws SQLException {
        Instant end = clock.instant();
        int millis = (int) Math.min(Integer.MAX_VALUE, Duration.between(start, end).toMillis());
        List<Finding> all = new ArrayList<>();
        for (var tool : wanted) {
            var outcome = outcomes.of(tool);
            var run = new AnalysisRun(Unset.ID, context.review().id(), tool, outcome.status(),
                    outcome.findings().size(), millis, outcome.message(), start, end);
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

