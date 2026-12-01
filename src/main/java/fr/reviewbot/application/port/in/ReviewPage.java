package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.Review;

import java.util.List;

/**
 * Une page de revues.
 *
 * @param items revues de la page, de la plus récente à la plus ancienne
 * @param page  numéro de la page (0 pour la première)
 * @param size  taille demandée
 * @param total nombre total de revues
 */
public record ReviewPage(List<Review> items, int page, int size, long total) {

    public ReviewPage {
        items = List.copyOf(items);
    }
}