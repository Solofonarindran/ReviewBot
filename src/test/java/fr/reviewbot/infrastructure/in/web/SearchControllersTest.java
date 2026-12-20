package fr.reviewbot.infrastructure.in.web;

import fr.reviewbot.application.port.in.*;
import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SearchControllersTest {

    private final QueryReviews reviews = mock(QueryReviews.class);

    private static Finding finding() {
        return new Finding(8, 3, Unset.ID, Unset.ID, "PMD", "R", ModalEnum.Category.CODE, ModalEnum.Severity.MAJOR,
                "A.java", 3, 3, "titre", "", "", true, "fp", Unset.INSTANT);
    }

    @Test
    void reviewListPassesEveryFilterToTheService() throws Exception {
        when(reviews.list(any(ReviewFilter.class), eq(1), eq(10)))
                .thenReturn(new ReviewPage(List.of(Review.queued(2, "5", "t", "a", "s", "m", "abc")), 1, 10, 11));
        var controller = new ReviewController(reviews);

        var page = controller.list(2, List.of(ModalEnum.Platform.GITHUB), List.of(ModalEnum.Verdict.BLOCKING),
                7, "login", 1, 10);

        var captor = ArgumentCaptor.forClass(ReviewFilter.class);
        verify(reviews).list(captor.capture(), eq(1), eq(10));
        assertThat(captor.getValue().repositoryId()).isEqualTo(2);
        assertThat(captor.getValue().platforms()).containsExactly(ModalEnum.Platform.GITHUB);
        assertThat(captor.getValue().verdicts()).containsExactly(ModalEnum.Verdict.BLOCKING);
        assertThat(captor.getValue().days()).isEqualTo(7);
        assertThat(captor.getValue().text()).isEqualTo("login");
        assertThat(page.total()).isEqualTo(11);
        assertThat(page.items()).hasSize(1);
    }

    @Test
    void reviewListWithoutFiltersMeansEverything() throws Exception {
        when(reviews.list(any(ReviewFilter.class), eq(0), eq(20))).thenReturn(new ReviewPage(List.of(), 0, 20, 0));

        new ReviewController(reviews).list(0, null, null, 0, "", 0, 20);

        var captor = ArgumentCaptor.forClass(ReviewFilter.class);
        verify(reviews).list(captor.capture(), eq(0), eq(20));
        assertThat(captor.getValue().platforms()).isEmpty();
        assertThat(captor.getValue().verdicts()).isEmpty();
    }

    @Test
    void reviewFindingsCarryTheFlag() throws Exception {
        var at = Instant.parse("2026-12-01T10:00:00Z");
        var flagged = new FindingView(finding(), true, "nari", "absurde", at);
        when(reviews.findingViews(any(FindingFilter.class))).thenReturn(Optional.of(List.of(flagged)));

        var result = new ReviewController(reviews).findings(3, null, null, List.of("PMD"), true, false, false);

        var captor = ArgumentCaptor.forClass(FindingFilter.class);
        verify(reviews).findingViews(captor.capture());
        assertThat(captor.getValue().reviewId()).isEqualTo(3);
        assertThat(captor.getValue().sources()).containsExactly("PMD");
        assertThat(captor.getValue().flagging()).isEqualTo(FindingFilter.Flagging.FLAGGED);
        assertThat(result).hasSize(1);
        assertThat(result.getFirst().reviewId()).isEqualTo(3);
        assertThat(result.getFirst().flag().flaggedBy()).isEqualTo("nari");
        assertThat(result.getFirst().flag().reason()).isEqualTo("absurde");
        assertThat(result.getFirst().flag().flaggedAt()).isEqualTo(at);
    }

    @Test
    void reviewFindingsOfAnUnknownReviewAreNotFound() throws Exception {
        when(reviews.findingViews(any(FindingFilter.class))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> new ReviewController(reviews).findings(9, null, null, null, null, false, false))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void flaggedParameterHasThreeStates() {
        assertThat(ReviewController.flaggingOf(null)).isEqualTo(FindingFilter.Flagging.ANY);
        assertThat(ReviewController.flaggingOf(true)).isEqualTo(FindingFilter.Flagging.FLAGGED);
        assertThat(ReviewController.flaggingOf(false)).isEqualTo(FindingFilter.Flagging.UNFLAGGED);
    }

    @Test
    void unflaggedFindingResponseHasNoFlag() {
        var response = fr.reviewbot.infrastructure.in.web.dto.FindingResponse.from(finding());

        assertThat(response.flag()).isNull();
        assertThat(response.reviewId()).isEqualTo(3);
    }

    @Test
    void globalFindingSearchIsPaged() throws Exception {
        when(reviews.findingPage(any(FindingFilter.class), eq(0), eq(20)))
                .thenReturn(new FindingPage(List.of(FindingView.unflagged(finding())), 0, 20, 1));

        var page = new FindingSearchController(reviews).search(4, null, List.of(ModalEnum.Severity.MAJOR), null,
                false, 0, 20);

        var captor = ArgumentCaptor.forClass(FindingFilter.class);
        verify(reviews).findingPage(captor.capture(), eq(0), eq(20));
        assertThat(captor.getValue().reviewId()).isEqualTo(Unset.ID);
        assertThat(captor.getValue().repositoryId()).isEqualTo(4);
        assertThat(captor.getValue().flagging()).isEqualTo(FindingFilter.Flagging.UNFLAGGED);
        assertThat(page.total()).isEqualTo(1);
        assertThat(page.items().getFirst().id()).isEqualTo(8);
    }

    @Test
    void falsePositiveStatsAreExposedWithTheirRate() throws Exception {
        when(reviews.falsePositiveStats()).thenReturn(List.of(new SourceStat("PMD", 4, 1)));

        var stats = new StatsController(reviews).falsePositives();

        assertThat(stats).hasSize(1);
        assertThat(stats.getFirst().source()).isEqualTo("PMD");
        assertThat(stats.getFirst().flagged()).isEqualTo(1);
        assertThat(stats.getFirst().rate()).isEqualTo(0.25);
    }

    @Test
    void connectionTestReportsTheOutcome() throws Exception {
        var connection = mock(TestConnection.class);
        when(connection.test(1)).thenReturn(Optional.of(new ConnectionResult(false, "GitHub refuse le jeton (401)")));
        when(connection.test(2)).thenReturn(Optional.empty());
        var controller = new RepositoryTestController(connection);

        var response = controller.test(1);

        assertThat(response.ok()).isFalse();
        assertThat(response.message()).contains("401");
        assertThatThrownBy(() -> controller.test(2)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void systemStatusIsMappedForTheScreen() {
        var at = Instant.parse("2026-12-01T10:00:00Z");
        var status = new SystemStatus(new SystemStatus.Queue(3, 1, 2, 2),
                List.of(new SystemStatus.Failure(5, "acme/shop", "12", "boom", at)),
                new SystemStatus.Capability(true, "Activé"), new SystemStatus.Capability(false, "bubblewrap introuvable"),
                true);

        var response = new SystemController(() -> status).status();

        assertThat(response.queue().queued()).isEqualTo(3);
        assertThat(response.queue().maxConcurrency()).isEqualTo(2);
        assertThat(response.recentFailures()).hasSize(1);
        assertThat(response.recentFailures().getFirst().repository()).isEqualTo("acme/shop");
        assertThat(response.llm().enabled()).isTrue();
        assertThat(response.sandbox().available()).isFalse();
        assertThat(response.sandbox().state()).isEqualTo("bubblewrap introuvable");
        assertThat(response.database().ok()).isTrue();
    }
}
