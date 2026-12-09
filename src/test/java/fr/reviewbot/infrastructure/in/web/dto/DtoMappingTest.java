package fr.reviewbot.infrastructure.in.web.dto;

import fr.reviewbot.application.port.in.RegisterResult;
import fr.reviewbot.application.port.in.ReviewDetail;
import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DtoMappingTest {

    private static final Instant T = Instant.parse("2026-11-20T10:00:00Z");

    @Test
    void repositoryResponseNeverExposesSecrets() {
        var repo = new Repository(3L, ModalEnum.Platform.GITHUB, "acme/shop", "https://github.com/acme/shop.git",
                "TOKEN-CHIFFRE", "SECRET-CHIFFRE", true, T, T);

        var response = RepositoryResponse.from(repo);

        assertEquals(3, response.id());
        assertTrue(response.hasApiToken());
        assertFalse(response.toString().contains("CHIFFRE"));
    }

    @Test
    void repositoryWithoutTokenSaysSo() {
        var repo = Repository.create(ModalEnum.Platform.GITLAB, "acme/shop", "https://gitlab.com/acme/shop.git", null, "s");

        assertFalse(RepositoryResponse.from(repo).hasApiToken());
    }

    @Test
    void registerRequestBuildsACommand() {
        var request = new RegisterRepositoryRequest(ModalEnum.Platform.GITHUB, "acme/shop", "https://github.com/a/b.git", null, "s");

        var command = request.toCommand();

        assertEquals(ModalEnum.Platform.GITHUB, command.platform());
        assertEquals("", command.apiToken());
        assertEquals("s", command.webhookSecret());
    }

    @Test
    void registeredResponseCarriesTheGeneratedSecret() {
        var repo = Repository.create(ModalEnum.Platform.GITHUB, "acme/shop", "https://github.com/a/b.git", null, "x");

        var response = RegisteredRepositoryResponse.from(new RegisterResult.Created(repo, "abc"));

        assertEquals("abc", response.webhookSecret());
    }

    @Test
    void reviewSummaryHidesUnsetValues() {
        var queued = Review.queued(1, "7", "Titre", "alice", "feat", "main", "sha");

        var response = ReviewSummaryResponse.from(queued);

        assertNull(response.coverageChangedLines());
        assertNull(response.startedAt());
        assertNull(response.finishedAt());
    }

    @Test
    void reviewSummaryShowsKnownValues() {
        var done = new Review(5L, 1, "7", "Titre", "alice", "feat", "main", "sha",
                ModalEnum.ReviewStatus.DONE, ModalEnum.Verdict.TO_FIX,
                0, 2, 3, new BigDecimal("71.50"), "", "", "", T, T, T);

        var response = ReviewSummaryResponse.from(done);

        assertEquals(new BigDecimal("71.50"), response.coverageChangedLines());
        assertEquals(T, response.startedAt());
        assertEquals(T, response.finishedAt());
        assertEquals(2, response.majorCount());
    }

    @Test
    void runResponseHidesUnknownDuration() {
        var unknown = AnalysisRun.notOk(1, ModalEnum.Tool.PMD, ModalEnum.RunStatus.SKIPPED, "pas de sources", Unset.INSTANT, Unset.INSTANT);
        var known = AnalysisRun.ok(1, ModalEnum.Tool.PMD, 4, 1200, T, T);

        assertNull(RunResponse.from(unknown).durationMs());
        assertNull(RunResponse.from(unknown).startedAt());
        assertEquals(1200, RunResponse.from(known).durationMs());
        assertEquals(T, RunResponse.from(known).finishedAt());
    }

    @Test
    void reviewDetailGathersTheReviewItsRunsAndCounts() {
        var review = Review.queued(1, "7", "Titre", "alice", "feat", "main", "sha");
        var run = AnalysisRun.ok(1, ModalEnum.Tool.CHECKSTYLE, 2, 10, T, T);

        var response = ReviewDetailResponse.from(new ReviewDetail(review, List.of(run), Map.of(ModalEnum.Severity.MAJOR, 2L)));

        assertEquals("feat", response.sourceBranch());
        assertEquals("sha", response.headCommitSha());
        assertEquals(1, response.runs().size());
        assertEquals(2L, response.findingsBySeverity().get(ModalEnum.Severity.MAJOR).longValue());
    }

    @Test
    void findingResponseHidesUnsetValues() {
        var finding = new Finding(9, 1, Unset.ID, Unset.ID, "LLM", null, ModalEnum.Category.CODE, ModalEnum.Severity.INFO, null,
                Unset.NUMBER, Unset.NUMBER, "Remarque", null, null, false, "fp", T);

        var response = FindingResponse.from(finding);

        assertNull(response.lineStart());
        assertNull(response.lineEnd());
        assertNull(response.mergedIntoId());
        assertEquals("", response.filePath());
    }

    @Test
    void findingResponseShowsLinesAndMerge() {
        var finding = new Finding(9, 1, Unset.ID, 4, "PMD", "R", ModalEnum.Category.BUG, ModalEnum.Severity.MAJOR, "A.java",
                10, 12, "t", "m", "s", true, "fp", T);

        var response = FindingResponse.from(finding);

        assertEquals(10, response.lineStart());
        assertEquals(12, response.lineEnd());
        assertEquals(4L, response.mergedIntoId());
        assertTrue(response.inDiff());
    }

    @Test
    void flagResponseMirrorsTheFlag() {
        var response = FlagResponse.from(new FindingFlag(2, 9, "alice", "voulu", T));

        assertEquals(9, response.findingId());
        assertEquals("alice", response.flaggedBy());
        assertEquals(T, response.flaggedAt());
    }

    @Test
    void pageResponseCopiesItsItems() {
        var items = new java.util.ArrayList<>(List.of("a"));
        var page = new PageResponse<>(items, 0, 20, 1);

        items.add("b");
        assertEquals(List.of("a"), page.items());
    }

    @Test
    void webhookResponseFactories() {
        assertNull(WebhookResponse.of("ignored", "x").reviewId());
        assertEquals(5L, WebhookResponse.of("queued", "x", 5).reviewId());
    }
}

