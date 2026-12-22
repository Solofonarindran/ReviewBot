package fr.reviewbot.service;

import fr.reviewbot.application.port.out.JobQueueStore;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.ReviewSearch;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Repository;
import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.ReviewFilter;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;


class SystemStatusServiceTest {

    private final JobQueueStore queue = mock(JobQueueStore.class);
    private final ReviewSearch reviews = mock(ReviewSearch.class);
    private final RepositoryStore repositories = mock(RepositoryStore.class);

    private Review failedReview() {
        var queued = Review.queued(1, "12", "titre", "nari", "feature", "main", "abc1234");
        return new Review(5L, 1, "12", "titre", "nari", "feature", "main", "abc1234",
                ModalEnum.ReviewStatus.FAILED, ModalEnum.Verdict.PENDING, 0, 0, 0, queued.coverageChangedLines(),
                "GitHub injoignable", "", "", Instant.parse("2026-12-01T10:00:00Z"), queued.startedAt(),
                Instant.parse("2026-12-01T10:05:00Z"));
    }

    @Test
    void reportsQueueCountsFailuresAndCapabilities() throws SQLException {
        when(queue.countByState(ModalEnum.JobState.QUEUED)).thenReturn(3L);
        when(queue.countByState(ModalEnum.JobState.RUNNING)).thenReturn(1L);
        when(queue.countByState(ModalEnum.JobState.FAILED)).thenReturn(2L);
        when(reviews.search(any(ReviewFilter.class), anyInt(), eq(0))).thenReturn(List.of(failedReview()));
        when(repositories.findById(1L)).thenReturn(Optional.of(
                Repository.create(ModalEnum.Platform.GITHUB, "acme/shop", "https://x/y.git", "", "s")));
        var service = new SystemStatusService(queue, reviews, repositories,
                new SystemStatusService.Environment(2, true, false));

        var status = service.status();

        assertThat(status.databaseOk()).isTrue();
        assertThat(status.queue().queued()).isEqualTo(3);
        assertThat(status.queue().running()).isEqualTo(1);
        assertThat(status.queue().failed()).isEqualTo(2);
        assertThat(status.queue().maxConcurrency()).isEqualTo(2);
        assertThat(status.llm().available()).isTrue();
        assertThat(status.sandbox().available()).isFalse();
        assertThat(status.sandbox().state()).contains("introuvable");
        assertThat(status.recentFailures()).hasSize(1);
        var failure = status.recentFailures().get(0);
        assertThat(failure.reviewId()).isEqualTo(5);
        assertThat(failure.repository()).isEqualTo("acme/shop");
        assertThat(failure.prNumber()).isEqualTo("12");
        assertThat(failure.message()).isEqualTo("GitHub injoignable");
        assertThat(failure.at()).isEqualTo(Instant.parse("2026-12-01T10:05:00Z"));
    }

    @Test
    void unknownRepositoryIsNamedById() throws SQLException {
        when(reviews.search(any(ReviewFilter.class), anyInt(), eq(0))).thenReturn(List.of(failedReview()));
        when(repositories.findById(anyLong())).thenReturn(Optional.empty());
        var service = new SystemStatusService(queue, reviews, repositories,
                new SystemStatusService.Environment(1, false, true));

        var status = service.status();

        assertThat(status.recentFailures().get(0).repository()).isEqualTo("dépôt 1");
        assertThat(status.llm().available()).isFalse();
        assertThat(status.llm().state()).contains("Désactivé");
        assertThat(status.sandbox().state()).contains("détecté");
    }

    @Test
    void unreachableDatabaseIsReportedInTheResult() throws SQLException {
        when(queue.countByState(any())).thenThrow(new SQLException("down"));
        var service = new SystemStatusService(queue, reviews, repositories,
                new SystemStatusService.Environment(2, false, false));

        var status = service.status();

        assertThat(status.databaseOk()).isFalse();
        assertThat(status.queue().queued()).isZero();
        assertThat(status.queue().maxConcurrency()).isEqualTo(2);
        assertThat(status.recentFailures()).isEmpty();
    }

    @Test
    void sandboxStateFromTheEnvironmentIsShownAsIs() {
        var service = new SystemStatusService(queue, reviews, repositories,
                new SystemStatusService.Environment(1, false, false, "bubblewrap ne démarre pas : refusé"));

        var status = service.status();

        assertThat(status.sandbox().available()).isFalse();
        assertThat(status.sandbox().state()).isEqualTo("bubblewrap ne démarre pas : refusé");
    }
}

