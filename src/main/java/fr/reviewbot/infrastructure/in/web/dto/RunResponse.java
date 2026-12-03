package fr.reviewbot.infrastructure.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.reviewbot.domain.model.AnalysisRun;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Unset;

import java.math.BigDecimal;
import java.time.Instant;

/** Une exécution d'outil d'analyse. */
public record RunResponse(
        long id,
        ModalEnum.Tool tool,
        ModalEnum.RunStatus status,
        int findingsCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer durationMs,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) String errorMessage,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant startedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant finishedAt) {

    public static RunResponse from(AnalysisRun r) {
        return new RunResponse(r.id(), r.tool(), r.status(), r.findingsCount(),
                Unset.isKnown(BigDecimal.valueOf(r.durationMs())) ? r.durationMs() : null,
                r.errorMessage(),
                Unset.isSet(r.startedAt()) ? r.startedAt() : null,
                Unset.isSet(r.finishedAt()) ? r.finishedAt() : null);
    }
}
