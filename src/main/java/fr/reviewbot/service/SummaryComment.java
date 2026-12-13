package fr.reviewbot.service;

import fr.reviewbot.domain.model.Finding;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.Unset;

import java.util.Comparator;
import java.util.List;

/**
 * Le texte du commentaire de synthèse publié sur la PR : verdict, compteurs et tableau des problèmes.
 *
 * <p>Les textes des problèmes viennent du modèle de langage, donc d'une source peu fiable : ils sont nettoyés
 * (pas de mention {@code @nom} qui notifierait quelqu'un, pas de HTML, pas de saut de ligne dans le tableau)
 * et le commentaire reste sous la limite de GitHub.
 */
final class SummaryComment {

    /** Nombre maximal de lignes du tableau. */
    static final int MAX_ROWS = 20;
    static final int MAX_CELL = 200;

    private SummaryComment() {
    }

    static String of(Review review, List<Finding> found) {
        var sorted = found.stream()
                .sorted(Comparator.comparing(Finding::severity)
                        .thenComparing(Finding::filePath)
                        .thenComparingInt(Finding::lineStart))
                .toList();
        var text = new StringBuilder();
        text.append("## ReviewBot : ").append(label(review.verdict())).append("\n\n");
        text.append("Commit `").append(shortSha(review.headCommitSha())).append("` : ")
                .append(count(found, ModalEnum.Severity.BLOCKING)).append(" bloquant(s), ")
                .append(count(found, ModalEnum.Severity.MAJOR)).append(" majeur(s), ")
                .append(count(found, ModalEnum.Severity.MINOR)).append(" mineur(s), ")
                .append(count(found, ModalEnum.Severity.INFO)).append(" info.\n");
        if (sorted.isEmpty()) {
            return text.append("\nAucun problème trouvé.\n").toString();
        }
        text.append("\n| Gravité | Emplacement | Remarque |\n|---|---|---|\n");
        sorted.stream().limit(MAX_ROWS).forEach(f -> text.append("| ").append(severityLabel(f.severity()))
                .append(" | ").append(place(f))
                .append(" | ").append(clean(f.title() + " : " + f.message())).append(" |\n"));
        if (sorted.size() > MAX_ROWS) {
            text.append("\n… et ").append(sorted.size() - MAX_ROWS).append(" autre(s) problème(s).\n");
        }
        return text.toString();
    }

    static String label(ModalEnum.Verdict verdict) {
        return switch (verdict) {
            case APPROVED -> "approuvée";
            case TO_FIX -> "à corriger";
            case BLOCKING -> "bloquée";
            case PENDING -> "en attente";
        };
    }

    private static String severityLabel(ModalEnum.Severity severity) {
        return switch (severity) {
            case BLOCKING -> "Bloquant";
            case MAJOR -> "Majeur";
            case MINOR -> "Mineur";
            case INFO -> "Info";
        };
    }

    private static String place(Finding f) {
        String path = f.filePath().isEmpty() ? "-" : "`" + f.filePath().replace("`", "") + "`";
        return f.lineStart() == Unset.NUMBER ? path : path + ":" + f.lineStart();
    }

    private static String shortSha(String sha) {
        return sha.length() > 7 ? sha.substring(0, 7) : sha;
    }

    private static long count(List<Finding> found, ModalEnum.Severity severity) {
        return found.stream().filter(f -> f.severity() == severity).count();
    }

    /** Une cellule de tableau sûre : une ligne, sans HTML, sans mention, sans barre verticale, tronquée. */
    static String clean(String raw) {
        String line = raw.replaceAll("\\s+", " ").trim()
                .replace("|", "\\|")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("@", "@​");
        return line.length() > MAX_CELL ? line.substring(0, MAX_CELL - 1) + "…" : line;
    }
}
