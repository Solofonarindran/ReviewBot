package fr.reviewbot.infrastructure.in.web;

import fr.reviewbot.application.port.in.QueryReviews;
import fr.reviewbot.domain.model.FindingFilter;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.infrastructure.in.web.dto.FindingResponse;
import fr.reviewbot.infrastructure.in.web.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/findings")
@Tag(name = "Problèmes", description = "Recherche de problèmes dans toutes les revues")
public final class FindingSearchController {

    private final QueryReviews reviews;

    public FindingSearchController(QueryReviews reviews) {
        this.reviews = Objects.requireNonNull(reviews, "reviews");
    }

    @GetMapping
    @Operation(summary = "Rechercher des problèmes",
            description = "Toutes revues confondues, les plus graves d'abord. Filtres cumulatifs : repositoryId "
                    + "(0 = tous), category, severity, source, flagged (true = faux positifs signalés, "
                    + "false = les autres). Les doublons fusionnés sont cachés.")
    public PageResponse<FindingResponse> search(
            @RequestParam(defaultValue = "0") @Min(0) long repositoryId,
            @RequestParam(required = false) List<ModalEnum.Category> category,
            @RequestParam(required = false) List<ModalEnum.Severity> severity,
            @RequestParam(required = false) List<String> source,
            @RequestParam(required = false) Boolean flagged,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) throws SQLException {
        var filter = new FindingFilter(0L, repositoryId,
                category == null ? null : new HashSet<>(category),
                severity == null ? null : new HashSet<>(severity),
                source == null ? null : new HashSet<>(source),
                ReviewController.flaggingOf(flagged), false, false);
        var result = reviews.findingPage(filter, page, size);
        return new PageResponse<>(result.items().stream().map(FindingResponse::from).toList(),
                result.page(), result.size(), result.total());
    }
}
