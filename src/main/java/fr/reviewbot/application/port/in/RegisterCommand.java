package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Unset;

import java.util.Objects;

/**
 * Demande d'enregistrement d'un dépôt. Aucun champ n'est null : voir {@link Unset}.
 *
 * @param platform      plateforme Git (obligatoire)
 * @param fullName      nom complet "owner/repo" (obligatoire)
 * @param cloneUrl      URL de clonage (obligatoire)
 * @param apiToken      jeton d'accès à la plateforme, en clair ("" si absent)
 * @param webhookSecret secret du webhook, en clair ("" pour en faire générer un)
 */
public record RegisterCommand(
        ModalEnum.Platform platform,
        String fullName,
        String cloneUrl,
        String apiToken,
        String webhookSecret) {

    public RegisterCommand {
        Objects.requireNonNull(platform, "platform");
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("fullName est obligatoire");
        }
        if (cloneUrl == null || cloneUrl.isBlank()) {
            throw new IllegalArgumentException("cloneUrl est obligatoire");
        }
        apiToken = Unset.text(apiToken);
        webhookSecret = Unset.text(webhookSecret);
    }
}
