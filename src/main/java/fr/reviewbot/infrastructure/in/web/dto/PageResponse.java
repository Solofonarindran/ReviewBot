package fr.reviewbot.infrastructure.in.web.dto;

import java.util.List;

/**
 * Une page de résultats.
 *
 * @param items éléments de la page
 * @param page  numéro de la page, à partir de 0
 * @param size  taille demandée
 * @param total nombre total d'éléments
 */
public record PageResponse<T>(List<T> items, int page, int size, long total) {

    public PageResponse {
        items = List.copyOf(items);
    }
}