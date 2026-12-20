package fr.reviewbot.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * État du système : file d'attente, échecs récents, modèle de langage, sandbox, base de données.
 *
 * @param queue          tâches par état
 * @param recentFailures dernières revues en échec, la plus récente d'abord
 * @param llm            modèle de langage local
 * @param sandbox        isolation des outils
 * @param databaseOk     vrai si la base répond
 */
public record SystemStatus(Queue queue, List<Failure> recentFailures, Capability llm, Capability sandbox,
                           boolean databaseOk) {

    public SystemStatus {
        Objects.requireNonNull(queue, "queue");
        Objects.requireNonNull(llm, "llm");
        Objects.requireNonNull(sandbox, "sandbox");
        recentFailures = List.copyOf(recentFailures);
    }

    /** Nombre de tâches par état et nombre maximal de tâches traitées en parallèle. */
    public record Queue(long queued, long running, long failed, int maxConcurrency) {
    }

    /** Une revue en échec. */
    public record Failure(long reviewId, String repository, String prNumber, String message, Instant at) {
    }

    /** Une fonction du système : disponible ou non, avec une phrase d'explication. */
    public record Capability(boolean available, String state) {
    }
}
