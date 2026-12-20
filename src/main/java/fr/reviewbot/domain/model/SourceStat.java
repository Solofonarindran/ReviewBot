package fr.reviewbot.domain.model;

import java.util.Objects;

/**
 * Pour une source (outil ou LLM) : combien de problèmes elle a trouvés et combien ont été signalés faux positifs.
 *
 * @param source   nom de la source
 * @param findings nombre de problèmes visibles (non fusionnés)
 * @param flagged  parmi eux, nombre de faux positifs signalés
 */
public record SourceStat(String source, long findings, long flagged) {

    public SourceStat {
        Objects.requireNonNull(source, "source");
        if (findings < 0 || flagged < 0 || flagged > findings) {
            throw new IllegalArgumentException("flagged doit être compris entre 0 et findings");
        }
    }

    /** Part de faux positifs entre 0 et 1 (0 s'il n'y a aucun problème). */
    public double rate() {
        return findings == 0 ? 0.0 : (double) flagged / findings;
    }
}

