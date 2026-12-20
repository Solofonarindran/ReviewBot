package fr.reviewbot.service;

import fr.reviewbot.application.port.in.FindingPage;
import fr.reviewbot.application.port.in.QueryReviews;
import fr.reviewbot.application.port.in.ReviewDetail;
import fr.reviewbot.application.port.in.ReviewPage;
import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.*;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Consultation des revues, de leurs exécutions d'outils et de leurs problèmes. */
public final class ReviewQueryService implements QueryReviews {

    private final ReviewStore reviews;
    private final AnalysisRunStore runs;
    private final FindingStore findings;
    private final ReviewSearch reviewSearch;
    private final FindingSearch findingSearch;

    public ReviewQueryService(ReviewStore reviews, AnalysisRunStore runs, FindingStore findings,ReviewSearch reviewSearch, FindingSearch findingSearch) {
        this.reviews = Objects.requireNonNull(reviews, "reviews");
        this.runs = Objects.requireNonNull(runs, "runs");
        this.findings = Objects.requireNonNull(findings, "findings");
        this.reviewSearch = Objects.requireNonNull(reviewSearch, "reviewSearch");
        this.findingSearch = Objects.requireNonNull(findingSearch, "findingSearch");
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
    public ReviewPage list(ReviewFilter filter, int page, int size) throws SQLException {
        Objects.requireNonNull(filter, "filter");
        checkPage(page, size);
        return new ReviewPage(reviewSearch.search(filter, size, offsetOf(page, size)), page, size,
                reviewSearch.count(filter));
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

    @Override
    public Optional<List<FindingView>> findingViews(FindingFilter filter) throws SQLException {
        Objects.requireNonNull(filter, "filter");
        if (!Unset.isSaved(filter.reviewId())) {
            throw new IllegalArgumentException("reviewId est obligatoire");
        }
        if (reviews.findById(filter.reviewId()).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(findingSearch.searchViews(filter, Integer.MAX_VALUE, 0));
    }

    @Override
    public FindingPage findingPage(FindingFilter filter, int page, int size) throws SQLException {
        Objects.requireNonNull(filter, "filter");
        checkPage(page, size);
        return new FindingPage(findingSearch.searchViews(filter, size, offsetOf(page, size)), page, size,
                findingSearch.count(filter));
    }

    @Override
    public List<SourceStat> falsePositiveStats() throws SQLException {
        return findingSearch.countBySource();
    }

    private static void checkPage(int page, int size) {
        if (page < 0 || size < 1) {
            throw new IllegalArgumentException("page doit être >= 0 et size >= 1");
        }
    }

    private static int offsetOf(int page, int size) {
        return (int) Math.min((long) page * size, Integer.MAX_VALUE);
    }
}
