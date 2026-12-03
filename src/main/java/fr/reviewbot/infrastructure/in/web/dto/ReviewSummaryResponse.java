package fr.reviewbot.infrastructure.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.Unset;

import java.math.BigDecimal;
import java.time.Instant;

/** Résumé d'une revue. Les valeurs "non renseignées" du domaine sont absentes du JSON. */
public record ReviewSummaryResponse(
        long id,
        long repositoryId,
        String prNumber,
        String prTitle,
        String prAuthor,
        ModalEnum.ReviewStatus status,
        ModalEnum.Verdict verdict,
        int blockingCount,
        int majorCount,
        int minorCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal coverageChangedLines,
        Instant queuedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant startedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant finishedAt) {

    public static ReviewSummaryResponse from(Review r) {
        return new ReviewSummaryResponse(r.id(), r.repositoryId(), r.prNumber(), r.prTitle(), r.prAuthor(),
                r.status(), r.verdict(), r.blockingCount(), r.majorCount(), r.minorCount(),
                Unset.isKnown(r.coverageChangedLines()) ? r.coverageChangedLines() : null,
                r.queuedAt(),
                Unset.isSet(r.startedAt()) ? r.startedAt() : null,
                Unset.isSet(r.finishedAt()) ? r.finishedAt() : null);
    }
}
