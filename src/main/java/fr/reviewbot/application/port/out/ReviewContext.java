package fr.reviewbot.application.port.out;

import fr.reviewbot.domain.model.Diffe;
import fr.reviewbot.domain.model.Repository;
import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.ReviewConfig;
import org.apache.commons.lang3.builder.Diff;

import java.util.Objects;

/**
 * Tout ce dont l'analyse a besoin.
 *
 * @param review     la revue en cours
 * @param repository le dépôt
 * @param config     configuration {@code .reviewbot.yml}
 * @param diff       modifications de la PR, fichiers exclus déjà retirés
 * @param access     de quoi relire les fichiers de la PR sur la plateforme (dépôt et jeton)
 */
public record ReviewContext(Review review, Repository repository, ReviewConfig config, Diffe diff,
                            RepositoryAccess access) {

    public ReviewContext {
        Objects.requireNonNull(review, "review");
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(diff, "diff");
        Objects.requireNonNull(access, "access");
    }

    /** Contexte sans jeton : suffisant pour les analyses qui ne relisent pas de fichier sur la plateforme. */
    public ReviewContext(Review review, Repository repository, ReviewConfig config, Diffe diff) {
        this(review, repository, config, diff, anonymous(repository));
    }

    private static RepositoryAccess anonymous(Repository repository) {
        Objects.requireNonNull(repository, "repository");
        return new RepositoryAccess(repository.platform(), repository.fullName(), "");
    }
}
