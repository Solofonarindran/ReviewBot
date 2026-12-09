package fr.reviewbot.service;

import fr.reviewbot.application.port.in.PullRequestEvent;
import fr.reviewbot.application.port.in.ReceivePullRequest;
import fr.reviewbot.application.port.in.SignatureVerifier;
import fr.reviewbot.application.port.in.WebhookOutcome;
import fr.reviewbot.application.port.out.JobQueueStore;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.ReviewStore;
import fr.reviewbot.application.port.out.SecretCipher;
import fr.reviewbot.domain.model.Repository;
import fr.reviewbot.domain.model.Review;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Reçoit les annonces de pull requests.
 * L'ordre des contrôles évite de révéler quoi que ce soit à un appelant non authentifié :
 * dépôt connu, puis signature, puis dépôt actif, puis doublon.
 * Une erreur de base de données ({@link SQLException}) n'est pas interceptée : elle remonte à l'appelant.
 */
public final class PullRequestService implements ReceivePullRequest {

    private final RepositoryStore repositories;
    private final ReviewStore reviews;
    private final JobQueueStore queue;
    private final SecretCipher cipher;
    private final Transaction transaction;

    /** Exécute un bloc de code dans une seule transaction (fourni par l'infrastructure). */
    @FunctionalInterface
    public interface Transaction {
        <T> T inTransaction(Work<T> work) throws SQLException, InterruptedException;

        /** Bloc exécuté dans la transaction : une {@link SQLException} annule la transaction et est relancée. */
        @FunctionalInterface
        interface Work<T> {
            T run() throws SQLException, InterruptedException;
        }
    }

    public PullRequestService(RepositoryStore repositories, ReviewStore reviews, JobQueueStore queue,
                              SecretCipher cipher, Transaction transaction) {
        this.repositories = Objects.requireNonNull(repositories, "repositories");
        this.reviews = Objects.requireNonNull(reviews, "reviews");
        this.queue = Objects.requireNonNull(queue, "queue");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.transaction = Objects.requireNonNull(transaction, "transaction");
    }

    @Override
    public WebhookOutcome receive(PullRequestEvent event, SignatureVerifier verifier) throws SQLException, InterruptedException {
        var found = repositories.findByPlatformAndFullName(event.platform(), event.repositoryFullName());
        if (found.isEmpty()) {
            return new WebhookOutcome.UnknownRepository();
        }
        var repository = found.get();
        if (!signatureIsValid(repository, verifier)) {
            return new WebhookOutcome.InvalidSignature();
        }
        if (!repository.enabled()) {
            return new WebhookOutcome.RepositoryDisabled();
        }
        return transaction.inTransaction(() -> {
            try {
                return queueReview(repository, event);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        });
    }

    private boolean signatureIsValid(Repository repository, SignatureVerifier verifier) {
        if (repository.webhookSecretEncrypted().isEmpty()) {
            return false;
        }
        return verifier.matches(cipher.decrypt(repository.webhookSecretEncrypted()));
    }

    private WebhookOutcome queueReview(Repository repository, PullRequestEvent event) throws SQLException, InterruptedException {
        var known = reviews.findByRepositoryId(repository.id()).stream()
                .filter(r -> r.prNumber().equals(event.prNumber()) && r.headCommitSha().equals(event.headCommitSha()))
                .findFirst();
        if (known.isPresent()) {
            return new WebhookOutcome.Duplicate(known.get().id());
        }
        var review = reviews.save(Review.queued(repository.id(), event.prNumber(), event.title(), event.author(),
                event.sourceBranch(), event.targetBranch(), event.headCommitSha()));
        var job = queue.enqueue(review.id());
        return new WebhookOutcome.Queued(review.id(), job.id());
    }
}

