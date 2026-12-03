package fr.reviewbot.infrastructure.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.reviewbot.application.port.in.RegisterResult;

/**
 * Réponse à un enregistrement.
 *
 * @param repository    le dépôt créé
 * @param webhookSecret secret généré par ReviewBot, visible uniquement dans cette réponse
 *                      (absent si l'appelant a fourni le sien)
 */
public record RegisteredRepositoryResponse(
        RepositoryResponse repository,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) String webhookSecret) {

    public static RegisteredRepositoryResponse from(RegisterResult.Created created) {
        return new RegisteredRepositoryResponse(
                RepositoryResponse.from(created.repository()), created.generatedWebhookSecret());
    }
}
