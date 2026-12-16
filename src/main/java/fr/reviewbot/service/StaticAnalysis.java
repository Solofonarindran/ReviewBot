package fr.reviewbot.service;

import fr.reviewbot.application.port.out.CodeChecker;
import fr.reviewbot.application.port.out.PullRequestSource;
import fr.reviewbot.application.port.out.ReviewAnalysis;
import fr.reviewbot.application.port.out.ReviewContext;
import fr.reviewbot.domain.model.FileDiff;
import fr.reviewbot.domain.model.Finding;
import fr.reviewbot.domain.model.Unset;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Analyse statique des fichiers Java de la PR avec des outils comme Checkstyle ou PMD.
 *
 * <p>Les fichiers modifiés sont relus sur la plateforme à la version de la PR et copiés dans un dossier temporaire,
 * supprimé ensuite. Les outils ne font que lire le code, ils ne l'exécutent jamais. Seules les violations sur
 * des lignes ajoutées ou modifiées par la PR sont gardées : le reste du fichier n'est pas le travail de l'auteur.
 */
public final class StaticAnalysis implements ReviewAnalysis {

    private static final Logger LOG = Logger.getLogger(StaticAnalysis.class.getName());
    private static final int MAX_TITLE = 120;
    private static final int MAX_MESSAGE = 2000;

    /**
     * Réglages de l'analyse.
     *
     * @param maxFiles     nombre maximal de fichiers analysés pour une PR
     * @param maxFileBytes taille maximale d'un fichier analysé, en octets (les plus gros sont ignorés)
     */
    public record Settings(int maxFiles, int maxFileBytes) {

        public Settings {
            if (maxFiles < 1) {
                throw new IllegalArgumentException("maxFiles doit être au moins 1");
            }
            if (maxFileBytes < 1) {
                throw new IllegalArgumentException("maxFileBytes doit être au moins 1");
            }
        }
    }

    private final PullRequestSource source;
    private final List<CodeChecker> checkers;
    private final Settings settings;

    public StaticAnalysis(PullRequestSource source, List<CodeChecker> checkers, Settings settings) {
        this.source = Objects.requireNonNull(source, "source");
        this.checkers = List.copyOf(checkers);
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public List<Finding> analyze(ReviewContext context) throws IOException, InterruptedException {
        var active = checkers.stream().filter(c -> context.config().isEnabled(c.tool())).toList();
        var files = context.diff().analyzableJavaFiles().stream().limit(settings.maxFiles()).toList();
        if (active.isEmpty() || files.isEmpty()) {
            return List.of();
        }
        Path root = Files.createTempDirectory("reviewbot-");
        try {
            var written = download(context, files, root);
            return written.isEmpty() ? List.of() : run(context, active, written, root);
        } finally {
            deleteQuietly(root);
        }
    }

    /** Copie les fichiers de la PR dans {@code root} ; renvoie ceux qui ont été copiés. */
    private List<FileDiff> download(ReviewContext context, List<FileDiff> files, Path root)
            throws IOException, InterruptedException {
        List<FileDiff> written = new ArrayList<>();
        for (FileDiff file : files) {
            Path target = root.resolve(file.path()).normalize();
            if (!target.startsWith(root)) {
                LOG.warning("Chemin ignoré (hors du dossier d'analyse) : " + file.path());
                continue;
            }
            var content = source.file(context.access(), file.path(), context.review().headCommitSha());
            if (content.isEmpty()) {
                continue;
            }
            byte[] bytes = content.get().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > settings.maxFileBytes()) {
                LOG.warning("Fichier trop gros ignoré : " + file.path() + " (" + bytes.length + " octets)");
                continue;
            }
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
            written.add(file);
        }
        return written;
    }

    private List<Finding> run(ReviewContext context, List<CodeChecker> active, List<FileDiff> written, Path root)
            throws IOException, InterruptedException {
        var paths = written.stream().map(FileDiff::path).toList();
        List<Finding> findings = new ArrayList<>();
        for (CodeChecker checker : active) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Analyse interrompue");
            }
            for (var violation : checker.check(root, paths)) {
                written.stream()
                        .filter(f -> f.path().equals(violation.path()) && f.addsLine(violation.line()))
                        .findFirst()
                        .ifPresent(f -> findings.add(toFinding(context.review().id(), checker, violation)));
            }
        }
        return findings;
    }

    private static Finding toFinding(long reviewId, CodeChecker checker, CodeChecker.Violation v) {
        String tool = checker.tool().name();
        String message = cut(v.message(), MAX_MESSAGE);
        return new Finding(Unset.ID, reviewId, Unset.ID, Unset.ID, tool, v.ruleId(), v.category(), v.severity(),
                v.path(), v.line(), v.line(), cut(v.message(), MAX_TITLE), message, "", true,
                fingerprint(tool, v), Unset.INSTANT);
    }

    static String fingerprint(String tool, CodeChecker.Violation v) {
        String normalized = v.message().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{Nd}]+", " ").trim();
        String key = tool + "|" + v.path() + "|" + v.line() + "|" + v.ruleId() + "|" + normalized;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    /** Un dossier temporaire qui reste n'est pas grave et ne doit pas masquer le vrai résultat : on le journalise. */
    private static void deleteQuietly(Path root) {
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public @NotNull FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Dossier temporaire non supprimé : " + root, e);
        }
    }
}
