package fr.reviewbot.application.port.in;


import fr.reviewbot.domain.model.*;

import java.sql.SQLException;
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

    /**
     * Page de revues selon des critères, de la plus récente à la plus ancienne.
     *
     * @param page numéro de la page, à partir de 0
     * @param size nombre de revues par page
     * @throws SQLException si la base est inaccessible
     */
    ReviewPage list(ReviewFilter filter, int page, int size) throws SQLException;

    /** Problèmes d'une revue avec leur signalement, vide si la revue n'existe pas. */
    Optional<List<FindingView>> findingViews(FindingFilter filter) throws SQLException;

    /** Page de problèmes, toutes revues confondues si {@code filter.reviewId()} vaut {@link Unset#ID}. */
    FindingPage findingPage(FindingFilter filter, int page, int size) throws SQLException;

    /** Part de faux positifs signalés pour chaque source. */
    List<SourceStat> falsePositiveStats() throws SQLException;
}