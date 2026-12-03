package fr.reviewbot.infrastructure.in.web;

import fr.reviewbot.application.port.in.QueryReviews;
import fr.reviewbot.domain.model.FindingFilter;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.infrastructure.in.web.dto.FindingResponse;
import fr.reviewbot.infrastructure.in.web.dto.PageResponse;
import fr.reviewbot.infrastructure.in.web.dto.ReviewDetailResponse;
import fr.reviewbot.infrastructure.in.web.dto.ReviewSummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/reviews")
@Tag(name = "Revues", description = "Revues de pull requests et problèmes trouvés")
public final class ReviewController {

    private final QueryReviews reviews;

    public ReviewController(QueryReviews reviews) {
        this.reviews = Objects.requireNonNull(reviews, "reviews");
    }

    @GetMapping
    @Operation(summary = "Lister les revues",
            description = "De la plus récente à la plus ancienne. repositoryId=0 (par défaut) : tous les dépôts.")
    public PageResponse<ReviewSummaryResponse> list(
            @RequestParam(defaultValue = "0") @Min(0) long repositoryId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var result = reviews.list(repositoryId, page, size);
        return new PageResponse<>(result.items().stream().map(ReviewSummaryResponse::from).toList(),
                result.page(), result.size(), result.total());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail d'une revue",
            description = "Avec les exécutions des outils et le nombre de problèmes par gravité.")
    public ReviewDetailResponse get(@PathVariable long id) {
        return reviews.detail(id).map(ReviewDetailResponse::from).orElseThrow(() -> notFound(id));
    }

    @GetMapping("/{id}/findings")
    @Operation(summary = "Problèmes d'une revue",
            description = "Les plus graves d'abord. Les doublons fusionnés sont cachés sauf includeMerged=true.")
    public List<FindingResponse> findings(
            @PathVariable long id,
            @RequestParam(required = false) List<ModalEnum.Category> category,
            @RequestParam(required = false) List<ModalEnum.Severity> severity,
            @RequestParam(defaultValue = "false") boolean inDiffOnly,
            @RequestParam(defaultValue = "false") boolean includeMerged) {
        var filter = new FindingFilter(id,
                category == null ? null : new HashSet<>(category),
                severity == null ? null : new HashSet<>(severity),
                inDiffOnly, includeMerged);
        return reviews.findings(filter)
                .map(found -> found.stream().map(FindingResponse::from).toList())
                .orElseThrow(() -> notFound(id));
    }

    private static ResponseStatusException notFound(long id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Revue introuvable : " + id);
    }
}
