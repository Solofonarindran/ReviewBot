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
 */
public record ReviewContext(Review review, Repository repository, ReviewConfig config, Diffe diff) {

    public ReviewContext {
        Objects.requireNonNull(review, "review");
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(diff, "diff");
    }
}