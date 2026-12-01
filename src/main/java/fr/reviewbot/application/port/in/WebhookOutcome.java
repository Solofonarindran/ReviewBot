package fr.reviewbot.application.port.in;


/** Ce que ReviewBot a fait d'une annonce de pull request. */
public sealed interface WebhookOutcome {

    /** Une revue et sa tâche ont été mises en file. */
    record Queued(long reviewId, long jobId) implements WebhookOutcome {
    }

    /** Cette PR, à ce commit, est déjà connue : rien n'est recréé. */
    record Duplicate(long reviewId) implements WebhookOutcome {
    }

    /** Aucun dépôt enregistré ne correspond. */
    record UnknownRepository() implements WebhookOutcome {
    }

    /** La signature ne correspond pas au secret du dépôt (ou le dépôt n'a pas de secret). */
    record InvalidSignature() implements WebhookOutcome {
    }

    /** Le dépôt est désactivé : l'annonce est ignorée. */
    record RepositoryDisabled() implements WebhookOutcome {
    }
}
