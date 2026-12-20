package fr.reviewbot.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SearchModelTest {

    private static Finding finding() {
        return new Finding(7, 1, Unset.ID, Unset.ID, "PMD", "R", ModalEnum.Category.CODE, ModalEnum.Severity.MAJOR,
                "A.java", 3, 3, "titre", "", "", true, "fp", Unset.INSTANT);
    }

    @Test
    void reviewFilterWithoutCriteriaMeansNoFilter() {
        var filter = ReviewFilter.all();
        assertThat(filter.repositoryId()).isEqualTo(Unset.ID);
        assertThat(filter.platforms()).isEmpty();
        assertThat(filter.verdicts()).isEmpty();
        assertThat(filter.statuses()).isEmpty();
        assertThat(filter.days()).isZero();
        assertThat(filter.text()).isEmpty();
    }

    @Test
    void reviewFilterNormalizesItsInputs() {
        var filter = new ReviewFilter(3, null, Set.of(ModalEnum.Verdict.TO_FIX), null, 7, "  login ");
        assertThat(filter.platforms()).isEmpty();
        assertThat(filter.verdicts()).containsExactly(ModalEnum.Verdict.TO_FIX);
        assertThat(filter.text()).isEqualTo("login");
        assertThat(ReviewFilter.ofRepository(3).repositoryId()).isEqualTo(3);
        assertThat(new ReviewFilter(0, null, null, null, 0, null).text()).isEmpty();
    }

    @Test
    void reviewFilterRefusesNegativeDays() {
        assertThatThrownBy(() -> new ReviewFilter(0, null, null, null, -1, ""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failedFilterTargetsFailedReviews() {
        assertThat(ReviewFilter.failed().statuses()).containsExactly(ModalEnum.ReviewStatus.FAILED);
    }

    @Test
    void findingFilterOfOneReviewHasNoOtherCriteria() {
        var filter = FindingFilter.visibleOf(5);
        assertThat(filter.reviewId()).isEqualTo(5);
        assertThat(filter.repositoryId()).isEqualTo(Unset.ID);
        assertThat(filter.sources()).isEmpty();
        assertThat(filter.flagging()).isEqualTo(FindingFilter.Flagging.ANY);
        assertThat(filter.includeMerged()).isFalse();
    }

    @Test
    void findingFilterCopiesItsSetsAndNeedsAFlaggingMode() {
        var filter = new FindingFilter(0, 2, null, null, Set.of("LLM"), FindingFilter.Flagging.FLAGGED, true, true);
        assertThat(filter.categories()).isEmpty();
        assertThat(filter.sources()).containsExactly("LLM");
        assertThatThrownBy(() -> new FindingFilter(0, 2, null, null, null, null, false, false))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void findingViewKnowsWhetherItIsFlagged() {
        var plain = FindingView.unflagged(finding());
        assertThat(plain.flagged()).isFalse();
        assertThat(plain.flaggedBy()).isEmpty();
        assertThat(plain.flaggedAt()).isEqualTo(Unset.INSTANT);

        var at = Instant.parse("2026-12-01T10:00:00Z");
        var flag = new FindingFlag(1, 7, "nari", "absurde", at);
        var flagged = FindingView.flagged(finding(), flag);
        assertThat(flagged.flagged()).isTrue();
        assertThat(flagged.flaggedBy()).isEqualTo("nari");
        assertThat(flagged.reason()).isEqualTo("absurde");
        assertThat(flagged.flaggedAt()).isEqualTo(at);
    }

    @Test
    void sourceStatComputesTheRate() {
        assertThat(new SourceStat("PMD", 4, 1).rate()).isEqualTo(0.25);
        assertThat(new SourceStat("PMD", 0, 0).rate()).isZero();
        assertThatThrownBy(() -> new SourceStat("PMD", 1, 2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SourceStat("PMD", -1, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}

