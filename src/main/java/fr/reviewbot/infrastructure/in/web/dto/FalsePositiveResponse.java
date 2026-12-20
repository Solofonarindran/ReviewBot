package fr.reviewbot.infrastructure.in.web.dto;

import fr.reviewbot.domain.model.SourceStat;

/**
 * Part de faux positifs d'une source.
 *
 * @param source   outil ou "LLM"
 * @param findings nombre de problèmes visibles
 * @param flagged  nombre signalés faux positifs
 * @param rate     part de faux positifs, entre 0 et 1
 */
public record FalsePositiveResponse(String source, long findings, long flagged, double rate) {

    public static FalsePositiveResponse from(SourceStat s) {
        return new FalsePositiveResponse(s.source(), s.findings(), s.flagged(), s.rate());
    }
}