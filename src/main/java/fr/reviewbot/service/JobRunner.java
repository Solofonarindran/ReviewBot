package fr.reviewbot.service;

import fr.reviewbot.application.port.in.ProcessJobs;
import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.*;
import org.apache.commons.lang3.builder.Diff;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Traite les tâches de la file : lit la PR sur la plateforme, lit {@code .reviewbot.yml}, lance l'analyse,
 * enregistre les problèmes et fait avancer la revue (RUNNING, puis DONE ou FAILED).
 *
 * <p>Une exception pendant le traitement ne remonte jamais : elle est notée sur la tâche, qui est remise en file
 * ou, si le nombre maximal de tentatives est atteint, marquée définitivement en échec.
 */
public final class  JobRunner implements ProcessJobs {

    /** Chemin du fichier de configuration à la racine du dépôt. */
    static final String CONFIG_PATH = ".reviewbot.yml";

    /** Ce que l'analyse a produit : la configuration lue dans le dépôt et les problèmes trouvés. */
    private record Analyzed(ReviewConfig config, List<Finding> found) {
    }

    /**
     * Réglages du traitement.
     *
     * @param maxAttempts  nombre de tentatives avant échec définitif
     * @param lockDuration durée pendant laquelle un worker garde une tâche avant qu'elle puisse être reprise
     */
    public record Settings(int maxAttempts, Duration lockDuration) {

        public Settings {
            if (maxAttempts < 1) {
                throw new IllegalArgumentException("maxAttempts doit être au moins 1");
            }
            Objects.requireNonNull(lockDuration, "lockDuration");
            if (lockDuration.isNegative() || lockDuration.isZero()) {
                throw new IllegalArgumentException("lockDuration doit être positive");
            }
        }
    }

    private final JobQueueStore queue;
    private final ReviewStore reviews;
    private final RepositoryStore repositories;
    private final FindingStore findings;
    private final PullRequestSource source;
    private final ReviewConfigParser configParser;
    private final ReviewAnalysis analysis;
    private final SecretCipher cipher;
    private final ReviewPublisher publisher;
    private final PullRequestService.Transaction transaction;
    private final Clock clock;
    private final Settings settings;

    public JobRunner(JobQueueStore queue, ReviewStore reviews, RepositoryStore repositories, FindingStore findings,
                     PullRequestSource source, ReviewConfigParser configParser, ReviewAnalysis analysis,
                     SecretCipher cipher, ReviewPublisher publisher, PullRequestService.Transaction transaction,
                     Clock clock, Settings settings) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.reviews = Objects.requireNonNull(reviews, "reviews");
        this.repositories = Objects.requireNonNull(repositories, "repositories");
        this.findings = Objects.requireNonNull(findings, "findings");
        this.source = Objects.requireNonNull(source, "source");
        this.configParser = Objects.requireNonNull(configParser, "configParser");
        this.analysis = Objects.requireNonNull(analysis, "analysis");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        this.transaction = Objects.requireNonNull(transaction, "transaction");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    /** Valeur de {@code maxAttempts} qui interdit toute nouvelle tentative : la tâche passe directement en échec. */
    private static final int NO_RETRY = 0;

    @Override
    public boolean runNext(String workerName) throws InterruptedException, SQLException, IOException {
        var claimed = queue.claimNext(workerName, settings.lockDuration());
        if (claimed.isEmpty()) {
            return false;
        }
        process(claimed.get());
        return true;
    }

    private void process(JobQueueEntry job) throws SQLException, InterruptedException, IOException {
        var review = reviews.findById(job.reviewId());
        if (review.isEmpty()) {
            queue.markFailed(job.id(), "Revue introuvable : " + job.reviewId(), NO_RETRY);
            return;
        }
        var repository = repositories.findById(review.get().repositoryId());
        if (repository.isEmpty()) {
            fail(job, review.get(), "Dépôt introuvable : " + review.get().repositoryId(), NO_RETRY);
        } else if (repository.get().enabled()) {
            review(job, review.get(), repository.get());
        } else {
            cancel(job, review.get());
        }
    }

    private void cancel(JobQueueEntry job, Review review) throws SQLException, InterruptedException{
        transaction.inTransaction(() -> {
            reviews.save(ReviewTransitions.cancelled(review, clock.instant()));
            return queue.markDone(job.id());

        });
    }

    private void review(JobQueueEntry job, Review queued, Repository repository) throws SQLException, InterruptedException {
        var running = reviews.save(ReviewTransitions.started(queued, clock.instant()));
        var access = accessOf(repository);
        Analyzed analyzed;
        try {
            analyzed = analyze(running, repository, access);
        } catch (IOException e) {
            fail(job, running, describe(e), settings.maxAttempts());
            return;
        }
       var finished = transaction.inTransaction(() -> {
            findings.saveAll(analyzed.found());
            var done = reviews.save(ReviewTransitions.finished(running, clock.instant(), analyzed.config().toSnapshot(),
                    count(analyzed.found(), ModalEnum.Severity.BLOCKING),
                    count(analyzed.found(), ModalEnum.Severity.MAJOR),
                    count(analyzed.found(), ModalEnum.Severity.MINOR)));
            queue.markDone(job.id());
           return done;
       });
        publisher.publish(access, finished, analyzed.found());
    }


    private RepositoryAccess accessOf(Repository repository) {
        return new RepositoryAccess(repository.platform(), repository.fullName(), token(repository));
    }

    private Analyzed analyze(Review review, Repository repository, RepositoryAccess access) throws IOException, InterruptedException, SQLException {
        var config = readConfig(access, review.headCommitSha());
        var diff = readDiff(access, review, config);
        var found = analysis.analyze(new ReviewContext(review, repository, config, diff));
        return new Analyzed(config, found);
    }




    /** Note l'erreur sur la tâche ; la revue suit, dans la même transaction : remise en attente ou échec définitif. */
    private void fail(JobQueueEntry job, Review review, String message) throws SQLException, InterruptedException {
        transaction.inTransaction(() -> {
            var updated = queue.markFailed(job.id(), message, settings.maxAttempts());
            return reviews.save(updated.state() == ModalEnum.JobState.FAILED
                    ? ReviewTransitions.failed(review, clock.instant(), message)
                    : ReviewTransitions.requeued(review));
        });
    }

    private static String describe(IOException error) {
        String text = error.getMessage();
        return text == null || text.isBlank() ? error.getClass().getSimpleName() : text;
    }

    private String token(Repository repository) {
        return repository.apiTokenEncrypted().isEmpty() ? "" : cipher.decrypt(repository.apiTokenEncrypted());
    }

    private ReviewConfig readConfig(RepositoryAccess access, String ref) throws IOException, InterruptedException {
        return source.file(access, CONFIG_PATH, ref)
                .map(configParser::parse)
                .orElseGet(ReviewConfig::defaults);
    }

    private Diffe readDiff(RepositoryAccess access, Review review, ReviewConfig config) throws IOException, InterruptedException {
        return UnifiedDiffParser.parse(source.diff(access, review.prNumber())).without(config::isExcluded);
    }

    private static int count(List<Finding> found, ModalEnum.Severity severity) {
        return  found.stream().filter(f -> f.severity() == severity).mapToInt(e->1).sum();
    }


    /**
     * Note l'erreur sur la tâche ; la revue suit, dans la même transaction : remise en attente s'il reste des
     * tentatives, échec définitif sinon.
     */
    private void fail(JobQueueEntry job, Review review, String message, int maxAttempts) throws SQLException, InterruptedException {
        transaction.inTransaction(() -> {
            var updated = queue.markFailed(job.id(), message, maxAttempts);
            return reviews.save(updated.state() == ModalEnum.JobState.FAILED
                    ? ReviewTransitions.failed(review, clock.instant(), message)
                    : ReviewTransitions.requeued(review));
        });
    }
    private static String describe(RuntimeException error) {
        String text = error.getMessage();
        return text == null || text.isBlank() ? error.getClass().getSimpleName() : text;
    }
}
