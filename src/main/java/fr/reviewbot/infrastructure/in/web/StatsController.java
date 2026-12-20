package fr.reviewbot.infrastructure.in.web;


import fr.reviewbot.application.port.in.QueryReviews;
import fr.reviewbot.infrastructure.in.web.dto.FalsePositiveResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/stats")
@Tag(name = "Statistiques", description = "Qualité des outils d'analyse")
public final class StatsController {

    private final QueryReviews reviews;

    public StatsController(QueryReviews reviews) {
        this.reviews = Objects.requireNonNull(reviews, "reviews");
    }

    @GetMapping("/false-positives")
    @Operation(summary = "Taux de faux positifs par outil",
            description = "Pour chaque source : problèmes visibles, problèmes signalés faux positifs, et leur rapport.")
    public List<FalsePositiveResponse> falsePositives() throws SQLException {
        return reviews.falsePositiveStats().stream().map(FalsePositiveResponse::from).toList();
    }
}

