package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.Repository;

import java.util.Objects;

/** Résultat d'un enregistrement de dépôt. */
public sealed interface RegisterResult {

    /**
     * Le dépôt vient d'être enregistré.
     *
     * @param repository             dépôt enregistré
     * @param generatedWebhookSecret secret généré par ReviewBot, à communiquer une seule fois ;
     *                               "" si l'appelant avait fourni le sien
     */
    record Created(Repository repository, String generatedWebhookSecret) implements RegisterResult {
        public Created {
            Objects.requireNonNull(repository, "repository");
            Objects.requireNonNull(generatedWebhookSecret, "generatedWebhookSecret");
        }
    }

    /** Un dépôt avec la même plateforme et le même nom existe déjà. */
    record AlreadyRegistered(Repository existing) implements RegisterResult {
        public AlreadyRegistered {
            Objects.requireNonNull(existing, "existing");
        }
    }
}