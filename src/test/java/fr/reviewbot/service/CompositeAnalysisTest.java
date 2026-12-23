package fr.reviewbot.service;

import fr.reviewbot.domain.model.ModalEnum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import fr.reviewbot.application.port.out.ReviewAnalysis;
import fr.reviewbot.application.port.out.ReviewContext;
import fr.reviewbot.domain.model.Diffe;
import fr.reviewbot.domain.model.Finding;
import fr.reviewbot.domain.model.Repository;
import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.ReviewConfig;
import fr.reviewbot.domain.model.Unset;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompositeAnalysisTest {

    private static Finding finding(String fingerprint) {
        return new Finding(Unset.ID, 1, Unset.ID, Unset.ID, "X", "R", ModalEnum.Category.CODE, ModalEnum.Severity.MINOR, "A.java", 1, 1,
                "t", "m", "", true, fingerprint, Unset.INSTANT);
    }

    private static ReviewContext context() {
        return new ReviewContext(Review.queued(1, "7", "T", "a", "f", "main", "sha"),
                Repository.create(ModalEnum.Platform.GITHUB, "acme/shop", "u", "", ""), ReviewConfig.defaults(), Diffe.empty());
    }

    @Test
    void joinsTheResultsInOrderWithoutDuplicates() throws IOException, InterruptedException, SQLException {
        ReviewAnalysis first = c -> List.of(finding("a"), finding("b"));
        ReviewAnalysis second = c -> List.of(finding("b"), finding("c"));

        var found = new CompositeAnalysis(List.of(first, second)).analyze(context());

        assertEquals(List.of("a", "b", "c"), found.stream().map(Finding::fingerprint).toList());
    }

    @Test
    void noPartMeansNoFinding() throws IOException, InterruptedException, SQLException {
        assertEquals(List.of(), new CompositeAnalysis(List.of()).analyze(context()));
    }

    @Test
    void aFailingPartFailsTheWholeAnalysis() {
        ReviewAnalysis failing = c -> {
            throw new IOException("panne");
        };

        assertThrows(IOException.class, () -> new CompositeAnalysis(List.of(failing)).analyze(context()));
    }

    @Test
    void exposesItsParts() {
        ReviewAnalysis part = c -> List.of();

        assertEquals(List.of(part), new CompositeAnalysis(List.of(part)).parts());
    }
}
