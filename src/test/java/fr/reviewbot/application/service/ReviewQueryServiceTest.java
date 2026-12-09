package fr.reviewbot.application.service;

import fr.reviewbot.application.port.in.QueryReviews;
import fr.reviewbot.application.port.out.AnalysisRunStore;
import fr.reviewbot.application.port.out.FindingStore;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.ReviewStore;
import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReviewQueryServiceTest {

    @Autowired
    private QueryReviews query;

    @Autowired
    private RepositoryStore repositories;

    @Autowired
    private ReviewStore reviews;

    @Autowired
    private AnalysisRunStore runs;

    @Autowired
    private FindingStore findings;

    private long repositoryId(String name) {
        return repositories.save(Repository.create(ModalEnum.Platform.GITHUB, name, "https://github.com/" + name + ".git",
                null, null)).id();
    }

    private Review review(long repositoryId, String pr) {
        return reviews.save(Review.queued(repositoryId, pr, "Titre " + pr, "alice", "feat", "main", "sha-" + pr));
    }

    private void finding(long reviewId, ModalEnum.Severity severity, ModalEnum.Category category, boolean inDiff, String fingerprint) throws Exception {
        findings.save(new Finding(Unset.ID, reviewId, Unset.ID, Unset.ID, "PMD", "R", category, severity,
                "A.java", 1, 1, "t " + fingerprint, "", "", inDiff, fingerprint, null));
    }

    @Test
    void listForOneRepositoryIsPagedNewestFirst() {
        long repo = repositoryId("acme/shop");
        long other = repositoryId("acme/blog");
        var r1 = review(repo, "1");
        var r2 = review(repo, "2");
        var r3 = review(repo, "3");
        review(other, "9");

        var firstPage = query.list(repo, 0, 2);
        var secondPage = query.list(repo, 1, 2);

        assertEquals(3, firstPage.total());
        assertEquals(List.of(r3.id(), r2.id()), firstPage.items().stream().map(Review::id).toList());
        assertEquals(List.of(r1.id()), secondPage.items().stream().map(Review::id).toList());
        assertTrue(query.list(repo, 5, 2).items().isEmpty());
    }

    @Test
    void listForAllRepositoriesUsesTheGlobalPage() {
        long before = reviews.count();
        review(repositoryId("acme/shop"), "1");
        review(repositoryId("acme/blog"), "2");

        var page = query.list(Unset.ID, 0, 1);

        assertEquals(before + 2, page.total());
        assertEquals(1, page.items().size());
        assertEquals("2", page.items().getFirst().prNumber());
    }

    @Test
    void listRejectsInvalidPaging() {
        assertThrows(IllegalArgumentException.class, () -> query.list(Unset.ID, -1, 10));
        assertThrows(IllegalArgumentException.class, () -> query.list(Unset.ID, 0, 0));
    }

    @Test
    void detailGathersRunsAndCounts() throws Exception{
        var review = review(repositoryId("acme/shop"), "1");
        runs.save(AnalysisRun.ok(review.id(), ModalEnum.Tool.PMD, 2, 10, Instant.now(), Instant.now()));
        finding(review.id(), ModalEnum.Severity.MAJOR, ModalEnum.Category.BUG, true, "a");
        finding(review.id(), ModalEnum.Severity.MAJOR, ModalEnum.Category.BUG, true, "b");
        finding(review.id(), ModalEnum.Severity.INFO, ModalEnum.Category.DOC, false, "c");

        var detail = query.detail(review.id()).orElseThrow();

        assertEquals(review.id(), detail.review().id());
        assertEquals(1, detail.runs().size());
        assertEquals(2L, detail.findingsBySeverity().get(ModalEnum.Severity.MAJOR).longValue());
        assertEquals(0L, detail.findingsBySeverity().get(ModalEnum.Severity.BLOCKING).longValue());
    }

    @Test
    void detailOfUnknownReviewIsEmpty() {
        assertTrue(query.detail(999_999L).isEmpty());
    }

    @Test
    void findingsFollowTheFilter() throws Exception {
        var review = review(repositoryId("acme/shop"), "1");
        finding(review.id(), ModalEnum.Severity.BLOCKING, ModalEnum.Category.SECURITY, true, "sec");
        finding(review.id(), ModalEnum.Severity.MINOR, ModalEnum.Category.STYLE, false, "style");

        var all = query.findings(FindingFilter.visibleOf(review.id())).orElseThrow();
        var inDiff = query.findings(new FindingFilter(review.id(), Set.of(), Set.of(), true, false)).orElseThrow();
        var security = query.findings(new FindingFilter(review.id(), Set.of(ModalEnum.Category.SECURITY), Set.of(), false, false))
                .orElseThrow();

        assertEquals(2, all.size());
        assertEquals(1, inDiff.size());
        assertEquals("sec", security.getFirst().fingerprint());
    }

    @Test
    void findingsOfUnknownReviewAreEmpty() {
        assertTrue(query.findings(FindingFilter.visibleOf(999_999L)).isEmpty());
    }
}
