package fr.reviewbot.domain.model;

import java.util.Objects;
import java.util.Set;

/**
 * Critères de recherche des problèmes d'une revue. Un ensemble vide veut dire "pas de filtre".
 *
 * @param reviewId     revue concernée
 * @param categories   catégories voulues (vide = toutes)
 * @param severities   gravités voulues (vide = toutes)
 * @param inDiffOnly   vrai pour ne garder que les problèmes sur des lignes modifiées par la PR
 * @param includeMerged faux pour cacher les doublons fusionnés
 */
public record FindingFilter(
        long reviewId,
        long repositoryId,
        Set<ModalEnum.Category> categories,
        Set<ModalEnum.Severity> severities,
        Set<String> sources,
        Flagging flagging,
        boolean inDiffOnly,
        boolean includeMerged) {

    /** Faut-il garder les problèmes signalés ? */
    public enum Flagging {
        ANY,
        FLAGGED,
        UNFLAGGED
    }

    public FindingFilter {
        Objects.requireNonNull(flagging, "flagging");
        categories = categories == null ? Set.of() : Set.copyOf(categories);
        severities = severities == null ? Set.of() : Set.copyOf(severities);
        sources = sources == null ? Set.of() : Set.copyOf(sources);
    }

    /** Critères d'une seule revue (sans filtre de source ni de signalement). */
    public FindingFilter(long reviewId, Set<ModalEnum.Category> categories, Set<ModalEnum.Severity> severities,
                         boolean inDiffOnly, boolean includeMerged) {
        this(reviewId, Unset.ID, categories, severities, Set.of(), Flagging.ANY, inDiffOnly, includeMerged);
    }

    /** Tous les problèmes visibles d'une revue (doublons cachés). */
    public static FindingFilter visibleOf(long reviewId) {
        return new FindingFilter(reviewId, Set.of(), Set.of(), false, false);
    }
}
