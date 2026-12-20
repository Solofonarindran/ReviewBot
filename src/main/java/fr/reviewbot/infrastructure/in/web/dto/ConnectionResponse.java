package fr.reviewbot.infrastructure.in.web.dto;

import fr.reviewbot.application.port.in.ConnectionResult;

/** Résultat d'un test de connexion à un dépôt. */
public record ConnectionResponse(boolean ok, String message) {

    public static ConnectionResponse from(ConnectionResult r) {
        return new ConnectionResponse(r.ok(), r.message());
    }
}

