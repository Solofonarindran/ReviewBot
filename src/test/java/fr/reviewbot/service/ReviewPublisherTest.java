package fr.reviewbot.service;

import fr.reviewbot.application.port.out.CommentPublisher;
import fr.reviewbot.application.port.out.PostedCommentStore;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.PostedComment;
import fr.reviewbot.domain.model.Review;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ReviewPublisherTest {

    private static final class FakePublisher implements CommentPublisher {

        final List<String> bodies = new ArrayList<>();
        final List<String> prs = new ArrayList<>();
        IOException error;

        @Override
        public String post(RepositoryAccess access, String prNumber, String body) throws IOException {
            if (error != null) {
                throw error;
            }
            prs.add(access.fullName() + "#" + prNumber);
            bodies.add(body);
            return "555";
        }
    }

    private static final class FakeComments implements PostedCommentStore {

        final List<PostedComment> saved = new ArrayList<>();

        @Override
        public PostedComment save(PostedComment comment) {
            saved.add(comment);
            return comment;
        }

        @Override
        public Optional<PostedComment> findById(long id) {
            return Optional.empty();
        }

        @Override
        public List<PostedComment> findByReviewId(long reviewId) {
            return saved;
        }

        @Override
        public List<PostedComment> findByReviewIdAndKind(long reviewId, ModalEnum.CommentKind kind) {
            return saved;
        }
    }

    private final RepositoryAccess access = new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop", "tok");
    private final Review review = Review.queued(4, "7", "T", "a", "f", "main", "sha");

    @Test
    void postsTheSummaryAndRemembersTheComment() throws SQLException, InterruptedException {
        var publisher = new FakePublisher();
        var comments = new FakeComments();

        new ReviewPublisher(publisher, comments).publish(access, review, List.of());

        assertEquals(List.of("acme/shop#7"), publisher.prs);
        assertTrue(publisher.bodies.get(0).startsWith("## ReviewBot"));
        assertEquals(1, comments.saved.size());
        assertEquals(ModalEnum.CommentKind.GLOBAL, comments.saved.get(0).kind());
        assertEquals("555", comments.saved.get(0).platformCommentId());
    }

    @Test
    void aFailedPublicationIsNotRecordedAndDoesNotThrow() throws SQLException, InterruptedException {
        var publisher = new FakePublisher();
        publisher.error = new IOException("GitHub injoignable");
        var comments = new FakeComments();

        new ReviewPublisher(publisher, comments).publish(access, review, List.of());

        assertTrue(comments.saved.isEmpty());
    }

    @Test
    void refusesNullCollaborators() {
        assertThrows(NullPointerException.class, () -> new ReviewPublisher(null, new FakeComments()));
        assertThrows(NullPointerException.class, () -> new ReviewPublisher(new FakePublisher(), null));
    }
}
