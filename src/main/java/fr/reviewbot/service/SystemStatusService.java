package fr.reviewbot.service;

import fr.reviewbot.application.port.in.QuerySystem;
import fr.reviewbot.application.port.in.SystemStatus;
import fr.reviewbot.application.port.out.JobQueueStore;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.ReviewSearch;
import fr.reviewbot.domain.model.*;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/** Rassemble l'état de la file, les échecs récents et ce qui est activé (modèle de langage, sandbox). */
public final class SystemStatusService implements QuerySystem {

    private static final int RECENT_FAILURES = 10;

    /**
     * Ce que la configuration dit du système.
     *
     * @param maxConcurrency   nombre de workers
     * @param llmEnabled       vrai si le modèle de langage est activé
     * @param sandboxAvailable vrai si l'isolation (bubblewrap) fonctionne
     * @param sandboxState     phrase qui explique l'état de l'isolation ("" pour le texte par défaut)
     */
    public record Environment(int maxConcurrency, boolean llmEnabled, boolean sandboxAvailable,
                              String sandboxState) {

        public Environment {
            Objects.requireNonNull(sandboxState, "sandboxState");
        }

        /** Environnement dont l'état de l'isolation est décrit par un texte standard. */
        public Environment(int maxConcurrency, boolean llmEnabled, boolean sandboxAvailable) {
            this(maxConcurrency, llmEnabled, sandboxAvailable, "");
        }
    }

    private final JobQueueStore queue;
    private final ReviewSearch reviews;
    private final RepositoryStore repositories;
    private final Environment environment;

    public SystemStatusService(JobQueueStore queue, ReviewSearch reviews, RepositoryStore repositories,
                               Environment environment) {
        this.queue = Objects.requireNonNull(queue, "queue");
        this.reviews = Objects.requireNonNull(reviews, "reviews");
        this.repositories = Objects.requireNonNull(repositories, "repositories");
        this.environment = Objects.requireNonNull(environment, "environment");
    }

    @Override
    public SystemStatus status() {
        var llm = new SystemStatus.Capability(environment.llmEnabled(),
                environment.llmEnabled() ? "Activé (chargé à la première revue)"
                        : "Désactivé (reviewbot.llm.enabled=false)");
        var sandbox = new SystemStatus.Capability(environment.sandboxAvailable(), sandboxState());
        try {
            var counts = new SystemStatus.Queue(
                    queue.countByState(ModalEnum.JobState.QUEUED),
                    queue.countByState(ModalEnum.JobState.RUNNING),
                    queue.countByState(ModalEnum.JobState.FAILED),
                    environment.maxConcurrency());
            List<SystemStatus.Failure> failures = reviews.search(ReviewFilter.failed(), RECENT_FAILURES, 0)
                    .stream().map(this::failureOf).toList();
            return new SystemStatus(counts, failures, llm, sandbox, true);
        } catch (SQLException e) {
            return new SystemStatus(new SystemStatus.Queue(0, 0, 0, environment.maxConcurrency()),
                    List.of(), llm, sandbox, false);
        }
    }

    private String sandboxState() {
        if (!environment.sandboxState().isEmpty()) {
            return environment.sandboxState();
        }
        return environment.sandboxAvailable() ? "bubblewrap détecté" : "bubblewrap introuvable";
    }

    private SystemStatus.Failure failureOf(Review review) {
        String repository = repositories.findById(review.repositoryId())
                .map(Repository::fullName).orElse("dépôt " + review.repositoryId());
        var at = Unset.isSet(review.finishedAt()) ? review.finishedAt() : review.queuedAt();
        return new SystemStatus.Failure(review.id(), repository, review.prNumber(), review.errorMessage(), at);
    }
}


