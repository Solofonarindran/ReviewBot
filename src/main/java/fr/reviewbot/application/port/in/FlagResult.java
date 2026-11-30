package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.FindingFlag;

import java.util.Objects;

/** Résultat d'un signalement "faux positif". */

public  sealed interface FlagResult {
    /** Le signalement vient d'être enregistré. */
    record Flagged(FindingFlag flag) implements FlagResult {
        public Flagged {
            Objects.requireNonNull(flag, "flag");
        }
    }

    /** Le problème signalé n'existe pas. */
    record FindingNotFound() implements FlagResult {
    }

    /** Le problème était déjà signalé. */
    record AlreadyFlagged(FindingFlag existing) implements FlagResult {
        public AlreadyFlagged {
            Objects.requireNonNull(existing, "existing");
        }
    }
}
