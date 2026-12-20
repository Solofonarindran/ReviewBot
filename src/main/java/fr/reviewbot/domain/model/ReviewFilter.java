package fr.reviewbot.domain.model;

import java.util.Set;

/**
 * Critères de recherche des revues. Un ensemble vide, un texte vide, {@link Unset#ID} ou 0 jour veut dire
 * « pas de filtre ».
 *
 * @param repositoryId dépôt voulu, {@link Unset#ID} pour tous
 * @param platforms    plateformes voulues
 * @param verdicts     verdicts voulus
 * @param statuses     états d'avancement voulus
 * @param days         ne garder que les revues mises en file depuis ce nombre de jours, 0 pour toutes
 * @param text         texte cherché dans le titre de la PR (sans tenir compte des majuscules)
 */
public record ReviewFilter(
        long repositoryId,
        Set<ModalEnum.Platform> platforms,
        Set<ModalEnum.Verdict> verdicts,
        Set<ModalEnum.ReviewStatus> statuses,
        int days,
        String text) {

    public ReviewFilter {
        if (days < 0) {
            throw new IllegalArgumentException("days ne peut pas être négatif");
        }
        platforms = platforms == null ? Set.of() : Set.copyOf(platforms);
        verdicts = verdicts == null ? Set.of() : Set.copyOf(verdicts);
        statuses = statuses == null ? Set.of() : Set.copyOf(statuses);
        text = Unset.text(text).strip();
    }

    /** Toutes les revues. */
    public static ReviewFilter all() {
        return new ReviewFilter(Unset.ID, Set.of(), Set.of(), Set.of(), 0, Unset.TEXT);
    }

    /** Les revues d'un dépôt ({@link Unset#ID} pour tous les dépôts). */
    public static ReviewFilter ofRepository(long repositoryId) {
        return new ReviewFilter(repositoryId, Set.of(), Set.of(), Set.of(), 0, Unset.TEXT);
    }

    /** Les revues en échec. */
    public static ReviewFilter failed() {
        return new ReviewFilter(Unset.ID, Set.of(), Set.of(), Set.of(ModalEnum.ReviewStatus.FAILED), 0, Unset.TEXT);
    }
}
