package fr.reviewbot.application.port.in;


import fr.reviewbot.domain.model.Finding;
import fr.reviewbot.domain.model.FindingFilter;

import java.util.List;
import java.util.Optional;

/** Port entrant : consulter les revues et leurs problèmes. */
public interface QueryReviews {

    /**
     * Page de revues, de la plus récente à la plus ancienne.
     *
     * @param repositoryId dépôt voulu, {@link fr.reviewbot.domain.model.Unset#ID} pour tous les dépôts
     * @param page         numéro de la page, à partir de 0
     * @param size         nombre de revues par page
     */
    ReviewPage list(long repositoryId, int page, int size);

    /** Détail d'une revue, vide si elle n'existe pas. */
    Optional<ReviewDetail> detail(long reviewId);

    /** Problèmes d'une revue selon des critères, vide si la revue n'existe pas. */
    Optional<List<Finding>> findings(FindingFilter filter);
}