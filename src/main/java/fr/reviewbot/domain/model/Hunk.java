package fr.reviewbot.domain.model;

import java.util.List;

/**
 * Un morceau de diff ("hunk") : une zone continue de lignes modifiées, avec un peu de contexte autour.
 *
 * @param newStart   première ligne de la zone dans la nouvelle version du fichier
 * @param newCount   nombre de lignes de la zone dans la nouvelle version
 * @param addedLines numéros (dans la nouvelle version) des lignes ajoutées ou modifiées
 */
public record Hunk(int newStart, int newCount, List<Integer> addedLines) {

    public Hunk {
        addedLines = List.copyOf(addedLines);
    }
}
