package fr.reviewbot.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReviewTransitionsTest {

    private static final Instant T1 = Instant.parse("2026-12-05T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-05T10:01:00Z");

    private static Review queued() {
        return Review.queued(7, "42", "Titre", "alice", "feature", "main", "abc");
    }

    @Test
    void startedMarksTheReviewRunning() {
        Review r = ReviewTransitions.started(queued(), T1);

        assertEquals(ModalEnum.ReviewStatus.RUNNING, r.status());
        assertEquals(T1, r.startedAt());
        assertEquals("42", r.prNumber());
        assertEquals(7, r.repositoryId());
    }

    @Test
    void finishedKeepsStartAndStoresCountsAndConfig() {
        Review running = ReviewTransitions.started(queued(), T1);

        Review r = ReviewTransitions.finished(running, T2, "{}", 1, 2, 3);

        assertEquals(ModalEnum.ReviewStatus.DONE, r.status());
        assertEquals(T1, r.startedAt());
        assertEquals(T2, r.finishedAt());
        assertEquals(1, r.blockingCount());
        assertEquals(2, r.majorCount());
        assertEquals(3, r.minorCount());
        assertEquals("{}", r.configSnapshot());
        assertTrue(r.errorMessage().isEmpty());
    }

    @Test
    void failedStoresTheError() {
        Review r = ReviewTransitions.failed(ReviewTransitions.started(queued(), T1), T2, "boum");

        assertEquals(ModalEnum.ReviewStatus.FAILED, r.status());
        assertEquals("boum", r.errorMessage());
        assertEquals(T2, r.finishedAt());
    }

    @Test
    void requeuedForgetsTheAttempt() {
        Review r = ReviewTransitions.requeued(ReviewTransitions.started(queued(), T1));

        assertEquals(ModalEnum.ReviewStatus.QUEUED, r.status());
        assertEquals(Unset.INSTANT, r.startedAt());
        assertEquals(Unset.INSTANT, r.finishedAt());
    }

    @Test
    void cancelledIsFinal() {
        Review r = ReviewTransitions.cancelled(queued(), T2);

        assertEquals(ModalEnum.ReviewStatus.CANCELLED, r.status());
        assertEquals(T2, r.finishedAt());
    }
}
