package fr.reviewbot.infrastructure.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.reviewbot.domain.model.FindingFlag;

import java.time.Instant;

/** Un signalement "faux positif". */
public record FlagResponse(
        long id,
        long findingId,
        String flaggedBy,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) String reason,
        Instant flaggedAt) {

    public static FlagResponse from(FindingFlag f) {
        return new FlagResponse(f.id(), f.findingId(), f.flaggedBy(), f.reason(), f.flaggedAt());
    }
}