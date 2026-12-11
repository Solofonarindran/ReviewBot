package fr.reviewbot.domain.model;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
     * Les modifications d'un fichier par la PR.
 *
 * @param path    chemin dans la nouvelle version (l'ancien chemin si le fichier est supprimé)
 * @param oldPath chemin avant la PR (égal à {@code path} sauf renommage)
 * @param kind    ajout, modification, suppression ou renommage
 * @param binary  vrai pour un fichier binaire : pas de lignes à analyser
 * @param hunks   zones modifiées
 */
public record FileDiff(String path, String oldPath, ModalEnum.ChangeKind kind, boolean binary, List<Hunk> hunks) {

    public FileDiff {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("path est obligatoire");
        }
        Objects.requireNonNull(kind, "kind");
        oldPath = (oldPath == null || oldPath.isBlank()) ? path : oldPath;
        hunks = List.copyOf(hunks);
    }

    /** Vrai pour un fichier source Java. */
    public boolean isJava() {
        return path.endsWith(".java");
    }

    /** Numéros de toutes les lignes ajoutées ou modifiées, dans l'ordre. */
    public Set<Integer> addedLines() {
        Set<Integer> lines = new TreeSet<>();
        hunks.forEach(hunk -> lines.addAll(hunk.addedLines()));
        return lines;
    }

    /** Vrai si cette ligne (nouvelle version) a été ajoutée ou modifiée par la PR. */
    public boolean addsLine(int line) {
        return hunks.stream().anyMatch(hunk -> hunk.addedLines().contains(line));
    }

    /** Vrai si cette ligne (nouvelle version) est dans une zone du diff, modifiée ou simplement affichée en contexte. */
    public boolean coversLine(int line) {
        return hunks.stream().anyMatch(hunk -> hunk.covers(line));
    }
}
