package fr.reviewbot.service;

import fr.reviewbot.application.port.out.*;
import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReviewQueryServiceSearchTest {

    private final ReviewStore reviews = mock(ReviewStore.class);
    private final ReviewSearch reviewSearch = mock(ReviewSearch.class);
    private final FindingSearch findingSearch = mock(FindingSearch.class);
    private final ReviewQueryService service = new ReviewQueryService(reviews, mock(AnalysisRunStore.class),
            mock(FindingStore.class), reviewSearch, findingSearch);

    private static Finding finding() {
        return new Finding(1, 1, Unset.ID, Unset.ID, "PMD", "R", ModalEnum.Category.CODE, ModalEnum.Severity.MAJOR,
                "A.java", 3, 3, "titre", "", "", true, "fp", Unset.INSTANT);
    }

    @Test
    void reviewPageAsksForTheRightWindow() throws SQLException {
        var filter = ReviewFilter.all();
        var review = Review.queued(1, "1", "t", "a", "s", "m", "abc");
        when(reviewSearch.search(filter, 20, 40)).thenReturn(List.of(review));
        when(reviewSearch.count(filter)).thenReturn(45L);

        var page = service.list(filter, 2, 20);

        assertThat(page.items()).containsExactly(review);
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.total()).isEqualTo(45);
    }

    @Test
    void reviewPageRefusesBadPaging() {
        assertThatThrownBy(() -> service.list(ReviewFilter.all(), -1, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.list(ReviewFilter.all(), 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void findingViewsOfAnUnknownReviewAreEmpty() throws SQLException {
        when(reviews.findById(9)).thenReturn(Optional.empty());
        assertThat(service.findingViews(FindingFilter.visibleOf(9))).isEmpty();
    }

    @Test
    void findingViewsOfAKnownReviewComeFromTheSearch() throws SQLException {
        var filter = FindingFilter.visibleOf(4);
        var view = FindingView.unflagged(finding());
        when(reviews.findById(4)).thenReturn(Optional.of(Review.queued(1, "1", "t", "a", "s", "m", "abc")));
        when(findingSearch.searchViews(filter, Integer.MAX_VALUE, 0)).thenReturn(List.of(view));

        assertThat(service.findingViews(filter)).contains(List.of(view));
    }

    @Test
    void findingViewsNeedAReview() {
        assertThatThrownBy(() -> service.findingViews(new FindingFilter(0, 1, null, null, null,
                FindingFilter.Flagging.ANY, false, false))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void findingPageAsksForTheRightWindow() throws SQLException {
        var filter = new FindingFilter(0, 1, null, null, null, FindingFilter.Flagging.FLAGGED, false, false);
        var view = FindingView.unflagged(finding());
        when(findingSearch.searchViews(filter, 10, 10)).thenReturn(List.of(view));
        when(findingSearch.count(filter)).thenReturn(11L);

        var page = service.findingPage(filter, 1, 10);

        assertThat(page.items()).containsExactly(view);
        assertThat(page.total()).isEqualTo(11);
        assertThatThrownBy(() -> service.findingPage(filter, 0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void falsePositiveStatsComeFromTheSearchPort() throws SQLException {
        when(findingSearch.countBySource()).thenReturn(List.of(new SourceStat("PMD", 4, 1)));

        assertThat(service.falsePositiveStats()).containsExactly(new SourceStat("PMD", 4, 1));
        verify(findingSearch).countBySource();
    }
}

