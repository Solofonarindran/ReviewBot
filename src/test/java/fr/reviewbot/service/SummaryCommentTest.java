package fr.reviewbot.service;

import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SummaryCommentTest {

    private static Review finished(int blocking, int major, int minor) {
        var started = ReviewTransitions.started(Review.queued(1, "7", "T", "a", "f", "main", "0123456789abcdef"),
                Instant.EPOCH);
        return ReviewTransitions.finished(started, Instant.EPOCH, "{}", blocking, major, minor);
    }

    private static Finding finding(ModalEnum.Severity severity, String path, int line, String title, String message) {
        return new Finding(Unset.ID, 1, Unset.ID, Unset.ID, "LLM", "", ModalEnum.Category.BUG, severity, path, line, line,
                title, message, "", true, title + path + line, Unset.INSTANT);
    }

    @Test
    void noFindingMeansApproved() {
        String text = SummaryComment.of(finished(0, 0, 0), List.of());
        assertEquals("## ReviewBot : approuvée", text.lines().findFirst().get());
        assertTrue(text.contains("Commit `0123456`"));
        assertTrue(text.contains("Aucun problème trouvé."));
        assertFalse(text.contains("| Gravité"));
    }

    @Test
    void theTableIsSortedBySeverityThenPlace() {
        var found = List.of(
                finding(ModalEnum.Severity.MINOR, "B.java", 3, "petit", "m"),
                finding(ModalEnum.Severity.BLOCKING, "Z.java", 9, "grave", "m"),
                finding(ModalEnum.Severity.MINOR, "A.java", 5, "autre", "m"));

        String text = SummaryComment.of(finished(1, 0, 2), found);

        assertEquals("## ReviewBot : bloquée", text.lines().findFirst().get());
        assertTrue(text.contains("1 bloquant(s), 0 majeur(s), 2 mineur(s), 0 info."));
        assertTrue(text.indexOf("grave") < text.indexOf("autre"));
        assertTrue(text.indexOf("autre") < text.indexOf("petit"));
        assertTrue(text.contains("| Bloquant | `Z.java`:9 | grave : m |"));
    }

    @Test
    void aFindingWithoutLineShowsOnlyTheFile() {
        String text = SummaryComment.of(finished(0, 1, 0),
                List.of(finding(ModalEnum.Severity.MAJOR, "A.java", Unset.NUMBER, "t", "m")));

        assertTrue(text.contains("| Majeur | `A.java` | t : m |"));
    }

    @Test
    void aFindingWithoutFileShowsADash() {
        String text = SummaryComment.of(finished(0, 0, 0),
                List.of(finding(ModalEnum.Severity.INFO, "", Unset.NUMBER, "t", "m")));

        assertTrue(text.contains("| Info | - | t : m |"));
    }

    @Test
    void onlyTheFirstRowsAreShown() {
        var found = new ArrayList<Finding>();
        for (int i = 0; i < SummaryComment.MAX_ROWS + 3; i++) {
            found.add(finding(ModalEnum.Severity.MINOR, "A.java", i + 1, "t" + i, "m"));
        }

        String text = SummaryComment.of(finished(0, 0, found.size()), found);

        assertTrue(text.contains("… et 3 autre(s) problème(s)."));
        assertEquals(SummaryComment.MAX_ROWS + 2, text.lines().filter(l -> l.startsWith("|")).count());
    }

    @Test
    void untrustedTextIsCleaned() {
        String cell = SummaryComment.clean("a|b\n@alice <script>x</script>\r\n  fin");

        assertFalse(cell.contains("\n"));
        assertFalse(cell.contains("@alice"));
        assertFalse(cell.contains("<script>"));
        assertTrue(cell.contains("a\\|b"));
        assertTrue(cell.endsWith("fin"));
    }

    @Test
    void longTextIsTruncated() {
        String cell = SummaryComment.clean("x".repeat(1000));

        assertEquals(SummaryComment.MAX_CELL, cell.length());
        assertTrue(cell.endsWith("…"));
    }

    @Test
    void everyVerdictHasALabel() {
        for (ModalEnum.Verdict verdict : ModalEnum.Verdict.values()) {
            assertFalse(SummaryComment.label(verdict).isBlank());
        }
    }
}
