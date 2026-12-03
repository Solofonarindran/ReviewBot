package fr.reviewbot.infrastructure.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Réponse à un appel de webhook.
 *
 * @param status   queued, duplicate, ignored, unknown-repository, invalid-signature ou invalid-payload
 * @param message  explication lisible
 * @param reviewId revue concernée (absent si aucune)
 */
public record WebhookResponse(
        String status,
        String message,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long reviewId) {

    public static WebhookResponse of(String status, String message) {
        return new WebhookResponse(status, message, null);
    }

    public static WebhookResponse of(String status, String message, long reviewId) {
        return new WebhookResponse(status, message, reviewId);
    }
}
