package fr.reviewbot.infrastructure.out.llm;

import fr.reviewbot.domain.model.FileDiff;
import fr.reviewbot.domain.model.Hunk;

import java.util.*;

/**
 * Découpe le diff en morceaux assez petits pour la fenêtre du modèle. Chaque morceau ne concerne qu'un fichier.
 *
 * <p>Le texte montré au modèle est la nouvelle version du code, une ligne par ligne, précédée de son numéro et
 * d'un {@code +} si la PR l'a ajoutée ou modifiée. Les lignes supprimées sont omises : elles coûtent des jetons et
 * le modèle n'a pas à les relire.
 */
final class DiffChunker {

    private static final int MAX_LINE_CHARS = 300;

    private DiffChunker() {
    }

    /**
     * Un morceau à relire.
     *
     * @param file le fichier concerné (pour contrôler ensuite les numéros de lignes de la réponse)
     * @param text le code numéroté à envoyer au modèle
     */
    record Piece(FileDiff file, String text) {
    }

    /** Une ligne prête à l'affichage, avec le fait qu'elle ait été modifiée par la PR. */
    private record Row(String text, boolean added) {
    }

    /**
     * @param files    les fichiers à relire
     * @param maxChars taille maximale du texte d'un morceau, en caractères
     * @return les morceaux, dans l'ordre des fichiers ; un fichier sans ligne ajoutée n'en donne aucun
     */
    static List<Piece> pieces(List<FileDiff> files, int maxChars) {
        List<Piece> pieces = new ArrayList<>();
        for (FileDiff file : files) {
            slice(file, rows(file), maxChars, pieces);
        }
        return pieces;
    }

    private static List<Row> rows(FileDiff file) {
        List<Row> rows = new ArrayList<>();
        boolean first = true;
        for (Hunk hunk : file.hunks()) {
            if (hunk.lines().isEmpty()) {
                continue;
            }
            if (!first) {
                rows.add(new Row("   ...", false));
            }
            first = false;
            Set<Integer> added = new HashSet<>(hunk.addedLines());
            for (int i = 0; i < hunk.lines().size(); i++) {
                int number = hunk.newStart() + i;
                boolean isAdded = added.contains(number);
                rows.add(new Row(String.format(Locale.ROOT, "%5d%s %s", number, isAdded ? "+" : " ",
                        truncate(hunk.lines().get(i))), isAdded));
            }
        }
        return rows;
    }

    private static void slice(FileDiff file, List<Row> rows, int maxChars, List<Piece> out) {
        StringBuilder current = new StringBuilder();
        boolean hasAdded = false;
        for (Row row : rows) {
            if (!current.isEmpty() && current.length() + row.text().length() + 1 > maxChars) {
                if (hasAdded) {
                    out.add(new Piece(file, current.toString()));
                }
                current.setLength(0);
                hasAdded = false;
            }
            current.append(row.text()).append('\n');
            hasAdded |= row.added();
        }
        if (hasAdded) {
            out.add(new Piece(file, current.toString()));
        }
    }

    private static String truncate(String line) {
        return line.length() <= MAX_LINE_CHARS ? line : line.substring(0, MAX_LINE_CHARS) + "…";
    }
}
