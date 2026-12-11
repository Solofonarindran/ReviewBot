package fr.reviewbot.domain.model;

import java.util.List;

/**
 * Un morceau de diff ("hunk") : une zone continue de lignes modifiées, avec un peu de contexte autour.
 *
 * @param newStart   première ligne de la zone dans la nouvelle version du fichier
 * @param newCount   nombre de lignes de la zone dans la nouvelle version
 * @param addedLines numéros (dans la nouvelle version) des lignes ajoutées ou modifiées
 * @param lines      texte des lignes de la zone dans la nouvelle version (contexte et lignes ajoutées, sans les
  *                   lignes supprimées), la première ayant le numéro {@code newStart}
 */
public record Hunk(int newStart, int newCount, List<Integer> addedLines, List<String> lines) {

    public Hunk {
        addedLines = List.copyOf(addedLines);
    }
    /** Zone dont on ne connaît pas le texte (seulement les numéros de lignes). */
    public Hunk(int newStart, int newCount, List<Integer> addedLines) {
        this(newStart, newCount, addedLines, List.of());
    }

    /** Vrai si cette ligne (nouvelle version) est dans la zone, qu'elle ait été modifiée ou non. */
    public boolean covers(int line) {
        return line >= newStart && line < newStart + newCount;
    }
}
