package fr.reviewbot.infrastructure.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.reviewbot.domain.model.Finding;
import fr.reviewbot.domain.model.FindingView;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Unset;

import java.math.BigDecimal;
import java.time.Instant;

/** Un problème trouvé dans le code. Les informations absentes ne sont pas dans le JSON. */
public record FindingResponse(
        long id,
        long reviewId,
        String source,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) String ruleId,
        ModalEnum.Category category,
        ModalEnum.Severity severity,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) String filePath,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer lineStart,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer lineEnd,
        String title,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) String message,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) String suggestion,
        boolean inDiff,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long mergedIntoId,
        @JsonInclude(JsonInclude.Include.NON_NULL) Flag flag) {

    /** Signalement "faux positif" posé par un humain. */
    public record Flag(String flaggedBy, @JsonInclude(JsonInclude.Include.NON_EMPTY) String reason, Instant flaggedAt) {
    }

    /** Un problème avec son éventuel signalement. */
    public static FindingResponse from(FindingView view) {
        var flag = view.flagged() ? new Flag(view.flaggedBy(), view.reason(), view.flaggedAt()) : null;
        return from(view.finding(), flag);
    }

    /** Un problème sans signalement. */
    public static FindingResponse from(Finding f) {
        return from(f, null);
    }

    private static FindingResponse from(Finding f, Flag flag) {
        return new FindingResponse(f.id(), f.reviewId(), f.source(), f.ruleId(), f.category(), f.severity(), f.filePath(),
                Unset.isKnown(BigDecimal.valueOf(f.lineStart())) ? f.lineStart() : null,
                Unset.isKnown(BigDecimal.valueOf(f.lineEnd())) ? f.lineEnd() : null,
                f.title(), f.message(), f.suggestion(), f.inDiff(),
                f.isMerged() ? f.mergedIntoId() : null, flag);
    }
}