package fr.reviewbot.application.port.in;

import java.sql.SQLException;

/** Port entrant : recevoir l'annonce d'une pull request à analyser. */
public interface ReceivePullRequest {

    /**
     * Vérifie la signature avec le secret du dépôt, puis met la revue et sa tâche en file
     * (les deux ensemble, ou aucune).
     *
     * @throws SQLException si la base de données est inaccessible ou refuse l'opération
     */
    WebhookOutcome receive(PullRequestEvent event, SignatureVerifier verifier) throws SQLException, InterruptedException;
}
