package fr.reviewbot.application.port.in;

/** Port entrant : recevoir l'annonce d'une pull request à analyser. */
public interface ReceivePullRequest {
    /**
     * Vérifie la signature avec le secret du dépôt, puis met la revue et sa tâche en file
     * (les deux ensemble, ou aucune).
     */
    WebhookOutcome receive(PullRequestEvent event, SignatureVerifier verifier);
}

