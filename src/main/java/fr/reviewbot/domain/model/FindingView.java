package fr.reviewbot.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Un problème avec son éventuel signalement "faux positif". Aucun champ n'est null : voir {@link Unset}.
 *
 * @param finding   le problème
 * @param flagged   vrai si un humain l'a signalé
 * @param flaggedBy auteur du signalement ("" si non signalé)
 * @param reason    raison du signalement ("" si aucune)
 * @param flaggedAt date du signalement ({@link Unset#INSTANT} si non signalé)
 */
public record FindingView(Finding finding, boolean flagged, String flaggedBy, String reason, Instant flaggedAt) {

    public FindingView {
        Objects.requireNonNull(finding, "finding");
        flaggedBy = Unset.text(flaggedBy);
        reason = Unset.text(reason);
        flaggedAt = Unset.instant(flaggedAt);
    }

    /** Un problème que personne n'a signalé. */
    public static FindingView unflagged(Finding finding) {
        return new FindingView(finding, false, Unset.TEXT, Unset.TEXT, Unset.INSTANT);
    }

    /** Un problème signalé. */
    public static FindingView flagged(Finding finding, FindingFlag flag) {
        return new FindingView(finding, true, flag.flaggedBy(), flag.reason(), flag.flaggedAt());
    }
}
