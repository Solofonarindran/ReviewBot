package fr.reviewbot.application.port.out;

import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.ReviewFilter;

import java.sql.SQLException;
import java.util.List;

/** Port sortant : recherche de revues selon des critères. */
public interface ReviewSearch {

    /** Revues correspondant aux critères, de la plus récente à la plus ancienne. */
    List<Review> search(ReviewFilter filter, int limit, int offset) throws SQLException;

    /** Nombre total de revues correspondant aux critères. */
    long count(ReviewFilter filter) throws SQLException;
}
