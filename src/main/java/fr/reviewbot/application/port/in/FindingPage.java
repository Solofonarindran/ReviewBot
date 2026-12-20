package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.FindingView;

import java.util.List;

/**
 * Une page de problèmes.
 *
 * @param items problèmes de la page, les plus graves d'abord
 * @param page  numéro de la page (0 pour la première)
 * @param size  taille demandée
 * @param total nombre total de problèmes correspondant aux critères
 */
public record FindingPage(List<FindingView> items, int page, int size, long total) {

    public FindingPage {
        items = List.copyOf(items);
    }
}
