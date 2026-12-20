package fr.reviewbot.infrastructure.out.persistence;

import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;


import static org.assertj.core.api.Assertions.assertThat;

/** Recherches de revues et de problèmes sur une vraie base ; chaque test est annulé à la fin. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SearchStoresTest {

    @Autowired
    RepositoryStore repositories;
    @Autowired
    ReviewStore reviews;
    @Autowired
    ReviewSearch reviewSearch;
    @Autowired
    FindingStore findings;
    @Autowired
    FindingSearch findingSearch;
    @Autowired FindingFlagStore flags;

    private Repository github;
    private Repository gitlab;

    @BeforeEach
    void repositories() {
        String unique = Long.toString(System.nanoTime());
        github = repositories.save(Repository.create(ModalEnum.Platform.GITHUB, "acme/search-" + unique,
                "https://github.com/acme/search.git", "", "s"));
        gitlab = repositories.save(Repository.create(ModalEnum.Platform.GITLAB, "acme/search-" + unique,
                "https://gitlab.com/acme/search.git", "", "s"));
    }

    private Review review(Repository repository, String title, ModalEnum.ReviewStatus status,
                          ModalEnum.Verdict verdict, Instant queuedAt) {
        return reviews.save(new Review(Unset.ID, repository.id(), "1", title, "nari", "feature", "main", "abc1234",
                status, verdict, 0, 0, 0, Unset.PERCENT, "", "", "", queuedAt, Unset.INSTANT, Unset.INSTANT));
    }

    private Review done(Repository repository, String title, ModalEnum.Verdict verdict) {
        return review(repository, title, ModalEnum.ReviewStatus.DONE, verdict, Unset.INSTANT);
    }

    private Finding finding(Review review, String source, ModalEnum.Severity severity, String path, int line)
            throws Exception {
        return findings.save(new Finding(Unset.ID, review.id(), Unset.ID, Unset.ID, source, "rule",
                ModalEnum.Category.CODE, severity, path, line, line, "titre " + path, "", "", true,
                source + path + line, Unset.INSTANT));
    }

    private static List<Long> ids(List<Review> found) {
        return found.stream().map(Review::id).toList();
    }

    // ---- revues

    @Test
    void reviewsAreFilteredByRepositoryNewestFirst() throws Exception {
        var old = review(github, "Vieille PR", ModalEnum.ReviewStatus.DONE, ModalEnum.Verdict.APPROVED,
                Instant.now().minus(10, ChronoUnit.DAYS));
        var r1 = done(github, "Fix login", ModalEnum.Verdict.APPROVED);
        var r2 = done(github, "Add payment", ModalEnum.Verdict.TO_FIX);
        done(gitlab, "Autre dépôt", ModalEnum.Verdict.APPROVED);
        var filter = ReviewFilter.ofRepository(github.id());

        assertThat(ids(reviewSearch.search(filter, 10, 0))).containsExactly(r2.id(), r1.id(), old.id());
        assertThat(reviewSearch.count(filter)).isEqualTo(3);
        assertThat(ids(reviewSearch.search(filter, 1, 1))).containsExactly(r1.id());
    }

    @Test
    void reviewsAreFilteredByVerdictAndStatus() throws Exception {
        done(github, "a", ModalEnum.Verdict.APPROVED);
        var toFix = done(github, "b", ModalEnum.Verdict.TO_FIX);
        var failed = review(github, "c", ModalEnum.ReviewStatus.FAILED, ModalEnum.Verdict.PENDING, Unset.INSTANT);

        var byVerdict = new ReviewFilter(github.id(), null, Set.of(ModalEnum.Verdict.TO_FIX), null, 0, "");
        var byStatus = new ReviewFilter(github.id(), null, null, Set.of(ModalEnum.ReviewStatus.FAILED), 0, "");

        assertThat(ids(reviewSearch.search(byVerdict, 10, 0))).containsExactly(toFix.id());
        assertThat(ids(reviewSearch.search(byStatus, 10, 0))).containsExactly(failed.id());
        assertThat(reviewSearch.count(byVerdict)).isEqualTo(1);
    }

    @Test
    void reviewsAreFilteredByPlatform() throws Exception {
        var onGithub = done(github, "a", ModalEnum.Verdict.APPROVED);
        var onGitlab = done(gitlab, "b", ModalEnum.Verdict.APPROVED);

        var found = ids(reviewSearch.search(
                new ReviewFilter(Unset.ID, Set.of(ModalEnum.Platform.GITLAB), null, null, 0, ""), 1000, 0));

        assertThat(found).contains(onGitlab.id()).doesNotContain(onGithub.id());
    }

    @Test
    void reviewsAreFilteredByAge() throws Exception {
        review(github, "Vieille", ModalEnum.ReviewStatus.DONE, ModalEnum.Verdict.APPROVED,
                Instant.now().minus(10, ChronoUnit.DAYS));
        var recent = done(github, "Récente", ModalEnum.Verdict.APPROVED);

        var lastWeek = new ReviewFilter(github.id(), null, null, null, 7, "");

        assertThat(ids(reviewSearch.search(lastWeek, 10, 0))).containsExactly(recent.id());
        assertThat(reviewSearch.count(lastWeek)).isEqualTo(1);
    }

    @Test
    void titleSearchIgnoresCaseAndTakesWildcardsLiterally() throws Exception {
        var login = done(github, "Fix LOGIN bug", ModalEnum.Verdict.APPROVED);
        done(github, "Add payment", ModalEnum.Verdict.APPROVED);
        var percent = done(github, "Couverture 100%_ok", ModalEnum.Verdict.APPROVED);

        assertThat(ids(reviewSearch.search(
                new ReviewFilter(github.id(), null, null, null, 0, "login"), 10, 0))).containsExactly(login.id());
        assertThat(ids(reviewSearch.search(
                new ReviewFilter(github.id(), null, null, null, 0, "%"), 10, 0))).containsExactly(percent.id());
        assertThat(ids(reviewSearch.search(
                new ReviewFilter(github.id(), null, null, null, 0, "_"), 10, 0))).containsExactly(percent.id());
        assertThat(reviewSearch.count(new ReviewFilter(github.id(), null, null, null, 0, "zzz"))).isZero();
    }

    // ---- problèmes

    @Test
    void findingsComeWithTheirFlagMostSevereFirst() throws Exception {
        var review = done(github, "PR", ModalEnum.Verdict.TO_FIX);
        var minor = finding(review, "CHECKSTYLE", ModalEnum.Severity.MINOR, "A.java", 1);
        var pmd = finding(review, "PMD", ModalEnum.Severity.MAJOR, "A.java", 3);
        var llm = finding(review, "LLM", ModalEnum.Severity.MAJOR, "B.java", 1);
        flags.save(FindingFlag.of(pmd.id(), "nari", "absurde"));

        var views = findingSearch.searchViews(FindingFilter.visibleOf(review.id()), 10, 0);

        assertThat(views.stream().map(v -> v.finding().id()).toList())
                .containsExactly(pmd.id(), llm.id(), minor.id());
        assertThat(views.getFirst().flagged()).isTrue();
        assertThat(views.getFirst().flaggedBy()).isEqualTo("nari");
        assertThat(views.getFirst().reason()).isEqualTo("absurde");
        assertThat(Unset.isSet(views.get(0).flaggedAt())).isTrue();
        assertThat(views.get(1).flagged()).isFalse();
        assertThat(views.get(1).flaggedBy()).isEmpty();
    }

    @Test
    void findingsAreFilteredBySourceAndFlag() throws Exception {
        var review = done(github, "PR", ModalEnum.Verdict.TO_FIX);
        finding(review, "CHECKSTYLE", ModalEnum.Severity.MINOR, "A.java", 1);
        var pmd = finding(review, "PMD", ModalEnum.Severity.MAJOR, "A.java", 3);
        var llm = finding(review, "LLM", ModalEnum.Severity.MAJOR, "B.java", 1);
        flags.save(FindingFlag.of(pmd.id(), "nari", ""));

        assertThat(search(review, Set.of("PMD"), FindingFilter.Flagging.ANY)).containsExactly(pmd.id());
        assertThat(search(review, Set.of("PMD", "LLM"), FindingFilter.Flagging.ANY))
                .containsExactly(pmd.id(), llm.id());
        assertThat(search(review, Set.of(), FindingFilter.Flagging.FLAGGED)).containsExactly(pmd.id());
        assertThat(search(review, Set.of(), FindingFilter.Flagging.UNFLAGGED)).hasSize(2).doesNotContain(pmd.id());
    }

    private List<Long> search(Review review, Set<String> sources, FindingFilter.Flagging flagging) throws Exception {
        var filter = new FindingFilter(review.id(), Unset.ID, null, null, sources, flagging, false, false);
        return findingSearch.searchViews(filter, 10, 0).stream().map(v -> v.finding().id()).toList();
    }

    @Test
    void mergedDuplicatesAreHiddenUnlessAsked() throws Exception {
        var review = done(github, "PR", ModalEnum.Verdict.TO_FIX);
        var main = finding(review, "PMD", ModalEnum.Severity.MAJOR, "A.java", 3);
        var duplicate = finding(review, "LLM", ModalEnum.Severity.MAJOR, "A.java", 4);
        findings.save(duplicate.mergedInto(main.id()));

        var visible = FindingFilter.visibleOf(review.id());
        var all = new FindingFilter(review.id(), null, null, true, true);

        assertThat(findingSearch.count(visible)).isEqualTo(1);
        assertThat(findingSearch.count(all)).isEqualTo(2);
        assertThat(findings.search(visible)).extracting(Finding::id).containsExactly(main.id());
    }

    @Test
    void findingsOfAllReviewsOfARepositoryArePaged() throws Exception {
        var first = done(github, "PR 1", ModalEnum.Verdict.TO_FIX);
        var second = done(github, "PR 2", ModalEnum.Verdict.TO_FIX);
        var other = done(gitlab, "PR 3", ModalEnum.Verdict.TO_FIX);
        var a = finding(first, "PMD", ModalEnum.Severity.BLOCKING, "A.java", 1);
        var b = finding(second, "PMD", ModalEnum.Severity.MINOR, "B.java", 1);
        finding(other, "PMD", ModalEnum.Severity.MAJOR, "C.java", 1);

        var filter = new FindingFilter(Unset.ID, github.id(), null, null, null, FindingFilter.Flagging.ANY,
                false, false);

        assertThat(findingSearch.count(filter)).isEqualTo(2);
        assertThat(findingSearch.searchViews(filter, 1, 0)).extracting(v -> v.finding().id()).containsExactly(a.id());
        assertThat(findingSearch.searchViews(filter, 1, 1)).extracting(v -> v.finding().id()).containsExactly(b.id());
    }

    @Test
    void countBySourceGivesTheFalsePositiveRate() throws Exception {
        var review = done(github, "PR", ModalEnum.Verdict.TO_FIX);
        var one = finding(review, "ZZ_A", ModalEnum.Severity.MAJOR, "A.java", 1);
        finding(review, "ZZ_A", ModalEnum.Severity.MAJOR, "A.java", 2);
        finding(review, "ZZ_B", ModalEnum.Severity.MAJOR, "B.java", 1);
        flags.save(FindingFlag.of(one.id(), "nari", ""));

        List<SourceStat> stats = findingSearch.countBySource();

        var a = stats.stream().filter(s -> s.source().equals("ZZ_A")).findFirst().orElseThrow();
        var b = stats.stream().filter(s -> s.source().equals("ZZ_B")).findFirst().orElseThrow();
        assertThat(a.findings()).isEqualTo(2);
        assertThat(a.flagged()).isEqualTo(1);
        assertThat(a.rate()).isEqualTo(0.5);
        assertThat(b.findings()).isEqualTo(1);
        assertThat(b.rate()).isZero();
    }

    @Test
    void searchViewsKeepsFlagsOutOfUnflaggedFindings() throws Exception {
        var review = done(github, "PR", ModalEnum.Verdict.TO_FIX);
        var plain = finding(review, "PMD", ModalEnum.Severity.MAJOR, "A.java", 1);

        List<FindingView> views = findingSearch.searchViews(FindingFilter.visibleOf(review.id()), 10, 0);

        assertThat(views).hasSize(1);
        assertThat(views.getFirst().finding().id()).isEqualTo(plain.id());
        assertThat(views.getFirst().flagged()).isFalse();
    }
}
