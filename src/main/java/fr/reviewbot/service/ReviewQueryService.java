package fr.reviewbot.service;

import fr.reviewbot.application.port.in.QueryReviews;
import fr.reviewbot.application.port.in.ReviewDetail;
import fr.reviewbot.application.port.in.ReviewPage;
import fr.reviewbot.application.port.out.AnalysisRunStore;
import fr.reviewbot.application.port.out.FindingStore;
import fr.reviewbot.application.port.out.ReviewStore;
import fr.reviewbot.domain.model.Finding;
import fr.reviewbot.domain.model.FindingFilter;
import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.Unset;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Consultation des revues, de leurs exécutions d'outils et de leurs problèmes. */
public final class ReviewQueryService implements QueryReviews {

    private final ReviewStore reviews;
    private final AnalysisRunStore runs;
    private final FindingStore findings;

    public ReviewQueryService(ReviewStore reviews, AnalysisRunStore runs, FindingStore findings) {
        this.reviews = Objects.requireNonNull(reviews, "reviews");
        this.runs = Objects.requireNonNull(runs, "runs");
        this.findings = Objects.requireNonNull(findings, "findings");
    }

    @Override
    public ReviewPage list(long repositoryId, int page, int size) {
        if (page < 0 || size < 1) {
            throw new IllegalArgumentException("page doit être >= 0 et size >= 1");
        }
        long offset = (long) page * size;
        if (!Unset.isSaved(repositoryId)) {
            int safeOffset = (int) Math.min(offset, Integer.MAX_VALUE);
            return new ReviewPage(reviews.findPage(size, safeOffset), page, size, reviews.count());
        }
        List<Review> all = reviews.findByRepositoryId(repositoryId);
        int from = (int) Math.min(offset, all.size());
        int to = (int) Math.min(offset + size, all.size());
        return new ReviewPage(all.subList(from, to), page, size, all.size());
    }

    @Override
    public Optional<ReviewDetail> detail(long reviewId) {
        return reviews.findById(reviewId).map(review -> {
            try {
                return new ReviewDetail(
                        review,
                        runs.findByReviewId(reviewId),
                        findings.countVisibleBySeverity(reviewId));
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Override
    public Optional<List<Finding>> findings(FindingFilter filter) {
        return reviews.findById(filter.reviewId()).map(review -> {
            try {
                return findings.search(filter);
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        });
    }
}
