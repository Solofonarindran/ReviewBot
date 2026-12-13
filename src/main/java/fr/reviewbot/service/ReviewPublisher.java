package fr.reviewbot.service;

import fr.reviewbot.application.port.out.CommentPublisher;
import fr.reviewbot.application.port.out.PostedCommentStore;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.Finding;
import fr.reviewbot.domain.model.JobQueueEntry;
import fr.reviewbot.domain.model.PostedComment;
import fr.reviewbot.domain.model.Review;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/**
 * Publie le commentaire de synthèse d'une revue terminée et garde la trace du commentaire publié.
 *
 * <p>Une publication qui échoue ({@link IOException}) n'annule pas la revue, qui est déjà terminée : l'erreur est
 * seulement journalisée et la revue reste consultable par l'API.
 */
public final class ReviewPublisher {

    private static final System.Logger LOG = System.getLogger(ReviewPublisher.class.getName());

    private final CommentPublisher publisher;
    private final PostedCommentStore comments;

    public ReviewPublisher(CommentPublisher publisher, PostedCommentStore comments) {
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        this.comments = Objects.requireNonNull(comments, "comments");
    }

    /**
     * @throws SQLException         si l'enregistrement du commentaire publié échoue
     * @throws InterruptedException si le thread est interrompu pendant la publication
     */
    public void publish(RepositoryAccess access, Review review, List<Finding> found)
            throws SQLException, InterruptedException {
        String commentId;
        try {
            commentId = publisher.post(access, review.prNumber(), SummaryComment.of(review, found));
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING,
                    "Commentaire non publié sur " + access.fullName() + "#" + review.prNumber(), e);
            return;
        }
        comments.save(PostedComment.global(review.id(), commentId));
    }
}
