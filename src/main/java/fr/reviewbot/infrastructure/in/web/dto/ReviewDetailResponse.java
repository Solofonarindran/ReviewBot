package fr.reviewbot.infrastructure.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.reviewbot.application.port.in.ReviewDetail;
import fr.reviewbot.domain.model.ModalEnum;

import java.util.List;
import java.util.Map;

/**
 * Détail d'une revue.
 *
 * @param review             résumé de la revue
 * @param sourceBranch       branche source de la PR
 * @param targetBranch       branche cible de la PR
 * @param headCommitSha      commit analysé
 * @param errorMessage       cause de l'échec (absent si la revue n'a pas échoué)
 * @param runs               exécutions des outils
 * @param findingsBySeverity nombre de problèmes visibles par gravité
 */
public record ReviewDetailResponse(
        ReviewSummaryResponse review,
        String sourceBranch,
        String targetBranch,
        String headCommitSha,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) String errorMessage,
        List<RunResponse> runs,
        Map<ModalEnum.Severity, Long> findingsBySeverity) {

    public static ReviewDetailResponse from(ReviewDetail d) {
        var r = d.review();
        return new ReviewDetailResponse(ReviewSummaryResponse.from(r), r.sourceBranch(), r.targetBranch(),
                r.headCommitSha(), r.errorMessage(),
                d.runs().stream().map(RunResponse::from).toList(), d.findingsBySeverity());
    }
}