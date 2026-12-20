package fr.reviewbot.application.service;

import fr.reviewbot.application.port.in.*;
import fr.reviewbot.application.port.out.JobQueueStore;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.ReviewStore;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.service.FlagService;
import fr.reviewbot.service.PullRequestService;
import fr.reviewbot.service.RepositoryService;
import fr.reviewbot.service.ReviewQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PullRequestServiceTest {

    private static final String SECRET = "le-secret-du-depot";

    @Autowired
    private ReceivePullRequest receive;

    @Autowired
    private ManageRepositories manage;

    @Autowired
    private RepositoryStore repositories;

    @Autowired
    private ReviewStore reviews;

    @Autowired
    private JobQueueStore queue;

    private long registeredRepository() {
        var created = (RegisterResult.Created) manage.register(new RegisterCommand(ModalEnum.Platform.GITHUB, "acme/shop",
                "https://github.com/acme/shop.git", "", SECRET));
        return created.repository().id();
    }

    private static PullRequestEvent event(String pr, String sha) {
        return new PullRequestEvent(ModalEnum.Platform.GITHUB, "acme/shop", pr, "Titre", "alice", "feat", "main", sha);
    }

    @Test
    void validAnnouncementQueuesTheReviewAndItsJob() throws Exception {
        long repositoryId = registeredRepository();

        var outcome = receive.receive(event("214", "sha1"), secret -> secret.equals(SECRET));

        var queued = (WebhookOutcome.Queued) outcome;
        var review = reviews.findById(queued.reviewId()).orElseThrow();
        assertEquals(repositoryId, review.repositoryId());
        assertEquals("214", review.prNumber());
        assertEquals("sha1", review.headCommitSha());
        assertEquals(ModalEnum.ReviewStatus.QUEUED, review.status());
        var job = queue.findById(queued.jobId()).orElseThrow();
        assertEquals(review.id(), job.reviewId());
        assertEquals(ModalEnum.JobState.QUEUED, job.state());
    }

    @Test
    void sameCommitTwiceIsADuplicate() throws SQLException, InterruptedException {
        registeredRepository();
        var first = (WebhookOutcome.Queued) receive.receive(event("214", "sha1"), secret -> true);

        var second = receive.receive(event("214", "sha1"), secret -> true);

        assertEquals(first.reviewId(), ((WebhookOutcome.Duplicate) second).reviewId());
        assertEquals(1, queue.findByReviewId(first.reviewId()).size());
    }

    @Test
    void newCommitOnTheSamePullRequestQueuesANewReview() throws SQLException, InterruptedException {
        registeredRepository();
        var first = (WebhookOutcome.Queued) receive.receive(event("214", "sha1"), secret -> true);

        var second = receive.receive(event("214", "sha2"), secret -> true);

        assertInstanceOf(WebhookOutcome.Queued.class, second);
        assertTrue(((WebhookOutcome.Queued) second).reviewId() != first.reviewId());
    }

    @Test
    void unknownRepositoryIsReported() throws SQLException, InterruptedException {
        assertInstanceOf(WebhookOutcome.UnknownRepository.class, receive.receive(event("1", "sha"), secret -> true));
    }

    @Test
    void wrongSignatureIsRefusedAndNothingIsQueued() throws SQLException, InterruptedException {
        long repositoryId = registeredRepository();

        var outcome = receive.receive(event("1", "sha"), secret -> false);

        assertInstanceOf(WebhookOutcome.InvalidSignature.class, outcome);
        assertTrue(reviews.findByRepositoryId(repositoryId).isEmpty());
    }

    @Test
    void verifierReceivesTheClearSecret() throws SQLException, InterruptedException {
        registeredRepository();
        var seen = new String[1];

        receive.receive(event("1", "sha"), secret -> {
            seen[0] = secret;
            return true;
        });

        assertEquals(SECRET, seen[0]);
    }

    @Test
    void repositoryWithoutSecretNeverAcceptsAnything() throws SQLException, InterruptedException {
        var saved = repositories.save(fr.reviewbot.domain.model.Repository.create(ModalEnum.Platform.GITHUB, "acme/shop",
                "https://github.com/acme/shop.git", null, null));

        var outcome = receive.receive(event("1", "sha"), secret -> true);

        assertInstanceOf(WebhookOutcome.InvalidSignature.class, outcome);
        assertTrue(reviews.findByRepositoryId(saved.id()).isEmpty());
    }

    @Test
    void disabledRepositoryIgnoresValidAnnouncements() throws SQLException, InterruptedException {
        long repositoryId = registeredRepository();
        manage.setEnabled(repositoryId, false);

        var outcome = receive.receive(event("1", "sha"), secret -> true);

        assertInstanceOf(WebhookOutcome.RepositoryDisabled.class, outcome);
        assertTrue(reviews.findByRepositoryId(repositoryId).isEmpty());
    }

    @Test
    void disabledRepositoryStillChecksTheSignatureFirst() throws SQLException, InterruptedException {
        long repositoryId = registeredRepository();
        manage.setEnabled(repositoryId, false);

        assertInstanceOf(WebhookOutcome.InvalidSignature.class, receive.receive(event("1", "sha"), secret -> false));
    }

    @Test
    void constructorsRejectNull() {
        assertThrows(NullPointerException.class, () -> new PullRequestService(null, null, null, null, null));
        assertThrows(NullPointerException.class, () -> new RepositoryService(null, null, null));
        assertThrows(NullPointerException.class, () -> new ReviewQueryService(null, null, null,null,null));
        assertThrows(NullPointerException.class, () -> new FlagService(null, null));
    }
}

