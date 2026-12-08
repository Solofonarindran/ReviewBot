package fr.reviewbot.application.port.out;


import fr.reviewbot.domain.model.ModalEnum;

import java.util.Objects;

/**
 * Ce qu'il faut pour parler à l'API d'une plateforme : laquelle, quel dépôt, quel jeton (en clair).
 * Le jeton n'apparaît pas dans {@code toString} pour ne jamais finir dans les logs.
 *
 * @param platform plateforme
 * @param fullName nom complet du dépôt, par exemple {@code owner/repo}
 * @param token    jeton d'accès, chaîne vide si le dépôt est public et sans jeton
 */
public record RepositoryAccess(ModalEnum.Platform platform, String fullName, String token) {

    public RepositoryAccess {
        Objects.requireNonNull(platform, "platform");
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("fullName est obligatoire");
        }
        token = token == null ? "" : token;
    }

    @Override
    public String toString() {
        return "RepositoryAccess[platform=" + platform + ", fullName=" + fullName + ", token=***]";
    }
}