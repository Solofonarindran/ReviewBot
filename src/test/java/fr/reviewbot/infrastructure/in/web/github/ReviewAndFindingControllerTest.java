package fr.reviewbot.infrastructure.in.web.github;

import fr.reviewbot.application.port.out.FindingStore;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.ReviewStore;
import fr.reviewbot.domain.model.*;
import fr.reviewbot.infrastructure.in.web.FindingController;
import fr.reviewbot.infrastructure.in.web.ReviewController;
import fr.reviewbot.infrastructure.in.web.dto.FlagRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReviewAndFindingControllerTest {

    @Autowired
    private ReviewController reviewController;

    @Autowired
    private FindingController findingController;

    @Autowired
    private RepositoryStore repositories;

    @Autowired
    private ReviewStore reviews;

    @Autowired
    private FindingStore findings;

    private Review savedReview() {
        var repo = repositories.save(Repository.create(ModalEnum.Platform.GITHUB, "acme/shop", "https://github.com/acme/shop.git",
                null, null));
        return reviews.save(Review.queued(repo.id(), "1", "Titre", "alice", "feat", "main", "sha"));
    }

    private Finding savedFinding(long reviewId, ModalEnum.Severity severity, ModalEnum.Category category, boolean inDiff, String fp) throws Exception {
        return findings.save(new Finding(Unset.ID, reviewId, Unset.ID, Unset.ID, "PMD", "R", category, severity,
                "A.java", 3, 3, "t " + fp, "m", "s", inDiff, fp, null));
    }

    @Test
    void listReturnsAPageOfSummaries() throws SQLException {
        var review = savedReview();

        var page = reviewController.list(review.repositoryId(), null, null, 0, "", 0, 20);

        assertEquals(1, page.total());
        assertEquals(review.id(), page.items().getFirst().id());
        assertEquals(0, page.page());
        assertEquals(20, page.size());
    }

    @Test
    void getReturnsTheDetailOrNotFound() {
        var review = savedReview();

        assertEquals("sha", reviewController.get(review.id()).headCommitSha());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> reviewController.get(999_999L)).getStatusCode());
    }

    @Test
    void findingsAreFilteredByQuery() throws Exception {
        var review = savedReview();
        savedFinding(review.id(), ModalEnum.Severity.BLOCKING, ModalEnum.Category.SECURITY, true, "sec");
        savedFinding(review.id(), ModalEnum.Severity.MINOR, ModalEnum.Category.STYLE, false, "style");

        var all = reviewController.findings(review.id(), null, null, null, null, false,false);
        var blocking = reviewController.findings(review.id(), null, List.of(ModalEnum.Severity.BLOCKING),null, null, false, false);
        var style = reviewController.findings(review.id(), List.of(ModalEnum.Category.STYLE), null, null, null,false, false);
        var inDiff = reviewController.findings(review.id(), null, null, null, null, true, false);

        assertEquals(2, all.size());
        assertEquals("BLOCKING", blocking.getFirst().severity().name());
        assertEquals(1, style.size());
        assertEquals(1, inDiff.size());
    }

    @Test
    void findingsOfUnknownReviewAreNotFound() {
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> reviewController.findings(999_999L, null, null, null, null, false, false)).getStatusCode());
    }

    @Test
    void flagThenUnflag() throws Exception {
        var finding = savedFinding(savedReview().id(), ModalEnum.Severity.MAJOR, ModalEnum.Category.BUG, true, "bug");

        var flag = findingController.flag(finding.id(), new FlagRequest("alice", "voulu"));
        assertEquals(finding.id(), flag.findingId());

        var conflict = assertThrows(ResponseStatusException.class,
                () -> findingController.flag(finding.id(), new FlagRequest("bob", null)));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

        findingController.unflag(finding.id());
        var missing = assertThrows(ResponseStatusException.class, () -> findingController.unflag(finding.id()));
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
    }

    @Test
    void flagOfUnknownFindingIsNotFound() {
        var error = assertThrows(ResponseStatusException.class,
                () -> findingController.flag(999_999L, new FlagRequest("alice", null)));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertTrue(String.valueOf(error.getReason()).contains("999999"));
    }
}
