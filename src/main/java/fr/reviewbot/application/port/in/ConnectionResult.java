package fr.reviewbot.application.port.in;

import java.util.Objects;

/**
 * Résultat d'un test de connexion à un dépôt.
 *
 * @param ok      vrai si la plateforme a répondu et accepté le jeton
 * @param message explication lisible
 */
public record ConnectionResult(boolean ok, String message) {

    public ConnectionResult {
        Objects.requireNonNull(message, "message");
    }
}
