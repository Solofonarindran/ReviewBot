package fr.reviewbot.service;

import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.*;
import fr.reviewbot.infrastructure.out.SnakeYamlReviewConfigParser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Le vrai JobRunner avec les vrais stores (HSQLDB en mémoire) et une fausse plateforme. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class JobRunnerTest {

    private static final String DIFF = """
            diff --git a/src/main/java/A.java b/src/main/java/A.java
            --- a/src/main/java/A.java
            +++ b/src/main/java/A.java
            @@ -1,1 +1,2 @@
             class A {
            +    int x;
            diff --git a/src/main/java/gen/G.java b/src/main/java/gen/G.java
            --- a/src/main/java/gen/G.java
            +++ b/src/main/java/gen/G.java
            @@ -1,1 +1,2 @@
             class G {
            +    int y;
            """;

    @Autowired
    private RepositoryStore repositories;
    @Autowired
    private ReviewStore reviews;
    @Autowired
    private JobQueueStore queue;
    @Autowired
    private FindingStore findings;
    @Autowired
    private PostedCommentStore comments;
    @Autowired
    private SecretCipher cipher;
    @Autowired
    private Clock clock;

    /** Fausse plateforme : réponses programmées, appels enregistrés. */
    private static final class FakeSource implements PullRequestSource {

        String diff = DIFF;
        Optional<String> config = Optional.empty();
        Exception diffError;
        final List<RepositoryAccess> accesses = new ArrayList<>();
        final List<String> files = new ArrayList<>();

        @Override
        public String diff(RepositoryAccess access, String prNumber) throws IOException, InterruptedException {
            accesses.add(access);
            if (diffError instanceof IOException io) {
                throw io;
            }
            if (diffError instanceof InterruptedException interrupted) {
                throw interrupted;
            }
            return diff;
        }

        @Override
        public Optional<String> file(RepositoryAccess access, String path, String ref) {
            accesses.add(access);
            files.add(path + "@" + ref);
            return config;
        }
    }

    /** Fausse publication : garde les commentaires, ou échoue si une erreur est programmée. */
    private static final class FakePublisher implements CommentPublisher {

        final List<String> bodies = new ArrayList<>();
        IOException error;

        @Override
        public String post(RepositoryAccess access, String prNumber, String body) throws IOException {
            if (error != null) {
                throw error;
            }
            bodies.add(access.fullName() + "#" + prNumber + "\n" + body);
            return "321";
        }
    }

    private final FakePublisher publisher = new FakePublisher();

    /** Analyse qui note ce qu'elle a reçu et renvoie des problèmes programmés. */
    private static final class RecordingAnalysis implements ReviewAnalysis {

        final List<ReviewContext> seen = new ArrayList<>();
        List<ModalEnum.Severity> severities = List.of();

        @Override
        public List<Finding> analyze(ReviewContext context) {
            seen.add(context);
            List<Finding> found = new ArrayList<>();
            for (ModalEnum.Severity severity : severities) {
                found.add(new Finding(Unset.ID, context.review().id(), Unset.ID, Unset.ID, "PMD", "R",
                        ModalEnum.Category.STYLE, severity, "src/main/java/A.java", 2, 2, "Titre " + found.size(),
                        "Message", "", true, "fp-" + found.size(), Unset.INSTANT));
            }
            return found;
        }
    }

    private JobRunner runner(FakeSource source, RecordingAnalysis analysis, int maxAttempts) {
        return new JobRunner(queue, reviews, repositories, findings, source, new SnakeYamlReviewConfigParser(),
                analysis, cipher, new ReviewPublisher(publisher, comments), new DirectTransaction(), clock,
                new JobRunner.Settings(maxAttempts, Duration.ofMinutes(10)));
    }

    private Repository savedRepository(boolean enabled) throws SQLException {
        var created = Repository.create(ModalEnum.Platform.GITHUB, "acme/shop", "https://github.com/acme/shop.git",
                cipher.encrypt("ghp_secret"), cipher.encrypt("hook"));
        var saved = repositories.save(created);
        return enabled ? saved : repositories.save(new Repository(saved.id(), saved.platform(), saved.fullName(),
                saved.cloneUrl(), saved.apiTokenEncrypted(), saved.webhookSecretEncrypted(), false,
                saved.created(), saved.updatedAt()));
    }

    private Review queuedReview(Repository repository) throws SQLException, InterruptedException {
        var review = reviews.save(Review.queued(repository.id(), "7", "Titre", "alice", "feature", "main", "sha7"));
        queue.enqueue(review.id());
        return review;
    }

    private JobQueueEntry jobOf(Review review) throws SQLException {
        return queue.findByReviewId(review.id()).get(0);
    }

    @Test
    void emptyQueueDoesNothing() throws SQLException, InterruptedException, IOException {
        assertFalse(runner(new FakeSource(), new RecordingAnalysis(), 3).runNext("w1"));
    }

    @Test
    void aSuccessfulReviewIsDone() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(true));
        var source = new FakeSource();
        var analysis = new RecordingAnalysis();
        analysis.severities = List.of(ModalEnum.Severity.BLOCKING, ModalEnum.Severity.MAJOR, ModalEnum.Severity.MAJOR, ModalEnum.Severity.MINOR, ModalEnum.Severity.INFO);

        assertTrue(runner(source, analysis, 3).runNext("w1"));

        var done = reviews.findById(review.id()).get();
        assertEquals(ModalEnum.ReviewStatus.DONE, done.status());
        assertEquals(1, done.blockingCount());
        assertEquals(2, done.majorCount());
        assertEquals(1, done.minorCount());
        assertTrue(Unset.isSet(done.startedAt()));
        assertTrue(Unset.isSet(done.finishedAt()));
        assertTrue(done.configSnapshot().startsWith("{\"tools\":"));
        assertEquals(ModalEnum.JobState.DONE, jobOf(review).state());
        assertEquals(5, findings.findByReviewId(review.id()).size());
    }

    @Test
    void aFinishedReviewIsCommentedOnThePullRequest() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(true));
        var analysis = new RecordingAnalysis();
        analysis.severities = List.of(ModalEnum.Severity.MAJOR);

        runner(new FakeSource(), analysis, 3).runNext("w1");

        assertEquals(1, publisher.bodies.size());
        assertEquals("acme/shop#7\n## ReviewBot : à corriger",
                publisher.bodies.get(0).lines().limit(2).collect(java.util.stream.Collectors.joining("\n")));
        var posted = comments.findByReviewId(review.id());
        assertEquals(1, posted.size());
        assertEquals("321", posted.get(0).platformCommentId());
    }

    @Test
    void aCommentFailureDoesNotUndoTheReview() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(true));
        publisher.error = new IOException("GitHub refuse");

        runner(new FakeSource(), new RecordingAnalysis(), 3).runNext("w1");

        assertEquals(ModalEnum.ReviewStatus.DONE, reviews.findById(review.id()).get().status());
        assertEquals(ModalEnum.JobState.DONE, jobOf(review).state());
        assertTrue(comments.findByReviewId(review.id()).isEmpty());
    }

    @Test
    void aFailedReviewIsNotCommented() throws SQLException, InterruptedException, IOException {
        queuedReview(savedRepository(true));
        var source = new FakeSource();
        source.diffError = new IOException("GitHub injoignable");

        runner(source, new RecordingAnalysis(), 1).runNext("w1");

        assertTrue(publisher.bodies.isEmpty());
    }

    @Test
    void theTokenIsDecryptedAndTheConfigReadAtTheHeadSha() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(true));
        var source = new FakeSource();

        runner(source, new RecordingAnalysis(), 3).runNext("w1");

        assertEquals(List.of(".reviewbot.yml@sha7"), source.files);
        assertTrue(source.accesses.stream().allMatch(a -> a.token().equals("ghp_secret")));
        assertTrue(source.accesses.stream().allMatch(a -> a.fullName().equals("acme/shop")));
        assertEquals(ModalEnum.ReviewStatus.DONE, reviews.findById(review.id()).get().status());
    }

    @Test
    void aRepositoryWithoutTokenIsReadAnonymously() throws SQLException, InterruptedException, IOException {
        var saved = repositories.save(Repository.create(ModalEnum.Platform.GITHUB, "acme/open", "https://github.com/acme/open.git",
                null, cipher.encrypt("hook")));
        var review = reviews.save(Review.queued(saved.id(), "1", "T", "a", "f", "main", "s"));
        queue.enqueue(review.id());
        var source = new FakeSource();

        runner(source, new RecordingAnalysis(), 3).runNext("w1");

        assertTrue(source.accesses.stream().allMatch(a -> a.token().isEmpty()));
    }

    @Test
    void theAnalysisReceivesTheDiffWithoutExcludedFiles() throws SQLException, InterruptedException, IOException {
        queuedReview(savedRepository(true));
        var source = new FakeSource();
        source.config = Optional.of("tools:\n  pmd: false\nexclude:\n  - \"**/gen/**\"\n");
        var analysis = new RecordingAnalysis();

        runner(source, analysis, 3).runNext("w1");

        var context = analysis.seen.get(0);
        assertEquals(ModalEnum.ReviewStatus.RUNNING, context.review().status());
        assertEquals(1, context.diff().files().size());
        assertTrue(context.diff().isChanged("src/main/java/A.java", 2));
        assertFalse(context.config().isEnabled(ModalEnum.Tool.PMD));
    }

    @Test
    void anInvalidConfigFileDoesNotStopTheReview() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(true));
        var source = new FakeSource();
        source.config = Optional.of("tools: [oups\n");
        var analysis = new RecordingAnalysis();

        runner(source, analysis, 3).runNext("w1");

        assertEquals(ModalEnum.ReviewStatus.DONE, reviews.findById(review.id()).get().status());
        assertEquals(1, analysis.seen.get(0).config().warnings().size());
        assertTrue(reviews.findById(review.id()).get().configSnapshot().contains("illisible"));
    }

    @Test
    void aFailureRequeuesTheReviewWhileAttemptsRemain() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(true));
        var source = new FakeSource();
        source.diffError = new IOException("GitHub injoignable");

        assertTrue(runner(source, new RecordingAnalysis(), 3).runNext("w1"));

        assertEquals(ModalEnum.JobState.QUEUED, jobOf(review).state());
        assertEquals("GitHub injoignable", jobOf(review).lastError());
        var requeued = reviews.findById(review.id()).get();
        assertEquals(ModalEnum.ReviewStatus.QUEUED, requeued.status());
        assertEquals(Unset.INSTANT, requeued.startedAt());
    }

    @Test
    void theLastFailureEndsTheReviewInFailed() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(true));
        var source = new FakeSource();
        source.diffError = new IOException("GitHub refuse le jeton (401)");
        var runner = runner(source, new RecordingAnalysis(), 2);

        runner.runNext("w1");
        runner.runNext("w1");

        assertEquals(ModalEnum.JobState.FAILED, jobOf(review).state());
        var failed = reviews.findById(review.id()).get();
        assertEquals(ModalEnum.ReviewStatus.FAILED, failed.status());
        assertEquals("GitHub refuse le jeton (401)", failed.errorMessage());
        assertTrue(Unset.isSet(failed.finishedAt()));
        assertFalse(runner.runNext("w1"));
    }

    @Test
    void anExceptionWithoutMessageUsesItsClassName() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(true));
        var source = new FakeSource();
        source.diffError = new IOException();

        runner(source, new RecordingAnalysis(), 1).runNext("w1");

        assertEquals("IOException", reviews.findById(review.id()).get().errorMessage());
    }

    @Test
    void aDisabledRepositoryCancelsTheReviewWithoutCallingThePlatform() throws SQLException, InterruptedException, IOException {
        var review = queuedReview(savedRepository(false));
        var source = new FakeSource();

        assertTrue(runner(source, new RecordingAnalysis(), 3).runNext("w1"));

        assertEquals(ModalEnum.ReviewStatus.CANCELLED, reviews.findById(review.id()).get().status());
        assertEquals(ModalEnum.JobState.DONE, jobOf(review).state());
        assertTrue(source.accesses.isEmpty());
    }

    @Test
    void anInterruptionLeavesTheJobLockedForLaterRecovery() throws SQLException, InterruptedException {
        var review = queuedReview(savedRepository(true));
        var source = new FakeSource();
        source.diffError = new InterruptedException("arrêt");

        assertThrows(InterruptedException.class, () -> runner(source, new RecordingAnalysis(), 3).runNext("w1"));

        assertEquals(ModalEnum.JobState.RUNNING, jobOf(review).state());
    }

    @Test
    void settingsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new JobRunner.Settings(0, Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> new JobRunner.Settings(1, Duration.ZERO));
        assertThrows(NullPointerException.class, () -> new JobRunner.Settings(1, null));
    }

    @Test
    void noAnalysisFindsNothing() throws SQLException, InterruptedException {
        var review = queuedReview(savedRepository(true));
        var context = new ReviewContext(review, savedRepositoryAgain(review), ReviewConfig.defaults(),
                fr.reviewbot.domain.model.Diffe.empty());

        assertTrue(new NoAnalysis().analyze(context).isEmpty());
    }

    private Repository savedRepositoryAgain(Review review) throws SQLException {
        return repositories.findById(review.repositoryId()).get();
    }

    /** Pont direct : le test est déjà dans une transaction (annulée à la fin), on exécute simplement le bloc. */
    private static final class DirectTransaction implements PullRequestService.Transaction {

        @Override
        public <T> T inTransaction(Work<T> work) throws SQLException, InterruptedException {
            return work.run();
        }
    }
}
