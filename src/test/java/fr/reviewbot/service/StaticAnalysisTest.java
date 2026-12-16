package fr.reviewbot.service;

import fr.reviewbot.domain.model.ModalEnum;

import fr.reviewbot.application.port.out.CodeChecker;
import fr.reviewbot.application.port.out.PullRequestSource;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.application.port.out.ReviewContext;
import fr.reviewbot.domain.model.Repository;
import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.ReviewConfig;
import fr.reviewbot.domain.model.UnifiedDiffParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StaticAnalysisTest {

    private static final String DIFF = """
            diff --git a/src/main/java/A.java b/src/main/java/A.java
            --- a/src/main/java/A.java
            +++ b/src/main/java/A.java
            @@ -1,2 +1,4 @@
             class A {
            +    int x;
            +    int y;
             }
            diff --git a/README.md b/README.md
            --- a/README.md
            +++ b/README.md
            @@ -1,1 +1,2 @@
             Titre
            +Texte
            """;

    /** Fausse plateforme : renvoie un contenu programmé pour chaque fichier demandé. */
    private static final class FakeSource implements PullRequestSource {

        Optional<String> content = Optional.of("class A {\n    int x;\n    int y;\n}\n");
        final List<String> asked = new ArrayList<>();

        @Override
        public String diff(RepositoryAccess access, String prNumber) {
            return DIFF;
        }

        @Override
        public Optional<String> file(RepositoryAccess access, String path, String ref) {
            asked.add(path + "@" + ref + ":" + access.token());
            return content;
        }
    }

    /** Faux outil : note les fichiers qu'il a vus sur le disque et renvoie des violations programmées. */
    private static final class FakeChecker implements CodeChecker {

        final ModalEnum.Tool tool;
        List<Violation> violations = List.of();
        List<String> seenPaths = List.of();
        String seenContent = "";
        int calls;

        FakeChecker(ModalEnum.Tool tool) {
            this.tool = tool;
        }

        @Override
        public ModalEnum.Tool tool() {
            return tool;
        }

        @Override
        public List<Violation> check(Path root, List<String> paths) throws IOException {
            calls++;
            seenPaths = paths;
            seenContent = Files.readString(root.resolve(paths.get(0)));
            return violations;
        }
    }

    private static CodeChecker.Violation violation(String path, int line, String message) {
        return new CodeChecker.Violation(path, line, "R1", message, ModalEnum.Severity.MINOR, ModalEnum.Category.STYLE);
    }

    private static ReviewContext context(ReviewConfig config) {
        var review = Review.queued(1, "7", "T", "a", "f", "main", "sha7");
        var repository = Repository.create(ModalEnum.Platform.GITHUB, "acme/shop", "u", "", "");
        return new ReviewContext(review, repository, config, UnifiedDiffParser.parse(DIFF),
                new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop", "tok"));
    }

    private final StaticAnalysis.Settings settings = new StaticAnalysis.Settings(10, 10_000);

    @Test
    void keepsOnlyViolationsOnChangedLines() throws IOException, InterruptedException {
        var checker = new FakeChecker(ModalEnum.Tool.PMD);
        checker.violations = List.of(violation("src/main/java/A.java", 2, "ajoutée"),
                violation("src/main/java/A.java", 1, "ancienne"),
                violation("src/main/java/A.java", 0, "fichier entier"),
                violation("src/main/java/Autre.java", 2, "autre fichier"));

        var found = new StaticAnalysis(new FakeSource(), List.of(checker), settings).analyze(context(ReviewConfig.defaults()));

        assertEquals(1, found.size());
        var finding = found.get(0);
        assertEquals("PMD", finding.source());
        assertEquals("R1", finding.ruleId());
        assertEquals("src/main/java/A.java", finding.filePath());
        assertEquals(2, finding.lineStart());
        assertEquals("ajoutée", finding.title());
        assertTrue(finding.inDiff());
    }

    @Test
    void readsJavaFilesAtTheHeadCommitWithTheToken() throws IOException, InterruptedException {
        var source = new FakeSource();
        var checker = new FakeChecker(ModalEnum.Tool.PMD);

        new StaticAnalysis(source, List.of(checker), settings).analyze(context(ReviewConfig.defaults()));

        assertEquals(List.of("src/main/java/A.java@sha7:tok"), source.asked);
        assertEquals(List.of("src/main/java/A.java"), checker.seenPaths);
        assertTrue(checker.seenContent.startsWith("class A {"));
    }

    @Test
    void theTemporaryFolderIsRemoved() throws IOException, InterruptedException {
        var folder = new ArrayList<Path>();
        var checker = new FakeChecker(ModalEnum.Tool.PMD);
        var spy = new CodeChecker() {
            @Override
            public ModalEnum.Tool tool() {
                return ModalEnum.Tool.PMD;
            }

            @Override
            public List<Violation> check(Path root, List<String> paths) throws IOException {
                folder.add(root);
                assertTrue(Files.exists(root.resolve(paths.get(0))));
                return List.of();
            }
        };

        new StaticAnalysis(new FakeSource(), List.of(spy), settings).analyze(context(ReviewConfig.defaults()));

        assertEquals(1, folder.size());
        assertFalse(Files.exists(folder.getFirst()));
        assertEquals(0, checker.calls);
    }

    @Test
    void aDisabledToolIsNotRun() throws IOException, InterruptedException {
        var checkstyle = new FakeChecker(ModalEnum.Tool.CHECKSTYLE);
        var pmd = new FakeChecker(ModalEnum.Tool.PMD);
        var config = ReviewConfig.defaults();
        var withoutPmd = new ReviewConfig(java.util.EnumSet.of(ModalEnum.Tool.CHECKSTYLE), config.excludes(), config.warnings());

        new StaticAnalysis(new FakeSource(), List.of(checkstyle, pmd), settings).analyze(context(withoutPmd));

        assertEquals(1, checkstyle.calls);
        assertEquals(0, pmd.calls);
    }

    @Test
    void aMissingOrOversizedFileIsSkipped() throws IOException, InterruptedException {
        var source = new FakeSource();
        var checker = new FakeChecker(ModalEnum.Tool.PMD);
        var analysis = new StaticAnalysis(source, List.of(checker), new StaticAnalysis.Settings(10, 5));

        assertTrue(analysis.analyze(context(ReviewConfig.defaults())).isEmpty());
        source.content = Optional.empty();
        assertTrue(new StaticAnalysis(source, List.of(checker), settings).analyze(context(ReviewConfig.defaults())).isEmpty());
        assertEquals(0, checker.calls);
    }

    @Test
    void noToolMeansNoWork() throws IOException, InterruptedException {
        var source = new FakeSource();

        assertTrue(new StaticAnalysis(source, List.of(), settings).analyze(context(ReviewConfig.defaults())).isEmpty());
        assertTrue(source.asked.isEmpty());
    }

    @Test
    void theFingerprintIsStable() {
        var v = violation("A.java", 3, "Variable inutilisée !");

        assertEquals(StaticAnalysis.fingerprint("PMD", v), StaticAnalysis.fingerprint("PMD", v));
        assertNotEquals(StaticAnalysis.fingerprint("PMD", v), StaticAnalysis.fingerprint("CHECKSTYLE", v));
    }

    @Test
    void rejectsInvalidSettings() {
        assertThrows(IllegalArgumentException.class, () -> new StaticAnalysis.Settings(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new StaticAnalysis.Settings(1, 0));
    }
}
