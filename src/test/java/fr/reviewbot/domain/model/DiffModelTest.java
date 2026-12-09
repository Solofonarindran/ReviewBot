package fr.reviewbot.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiffModelTest {

    @Test
    void emptyDiffHasNothing() {
        assertTrue(Diffe.empty().files().isEmpty());
        assertEquals(0, Diffe.empty().addedLineCount());
        assertTrue(Diffe.empty().file("A.java").isEmpty());
    }

    @Test
    void fileDiffRequiresAPath() {
        assertThrows(IllegalArgumentException.class,
                () -> new FileDiff(" ", "x", ModalEnum.ChangeKind.ADDED, false, List.of()));
    }

    @Test
    void oldPathDefaultsToPath() {
        FileDiff file = new FileDiff("A.java", "", ModalEnum.ChangeKind.ADDED, false, List.of());

        assertEquals("A.java", file.oldPath());
    }

    @Test
    void javaDetectionUsesTheExtension() {
        assertTrue(new FileDiff("A.java", "", ModalEnum.ChangeKind.ADDED, false, List.of()).isJava());
        assertFalse(new FileDiff("A.xml", "", ModalEnum.ChangeKind.ADDED, false, List.of()).isJava());
    }

    @Test
    void hunkAndDiffListsAreCopied() {
        var lines = new java.util.ArrayList<>(List.of(1));
        Hunk hunk = new Hunk(1, 1, lines);
        lines.add(2);

        assertEquals(List.of(1), hunk.addedLines());
        assertThrows(UnsupportedOperationException.class, () -> hunk.addedLines().add(3));
    }

    @Test
    void binaryJavaFilesAreNotAnalyzable() {
        var binary = new FileDiff("A.java", "", ModalEnum.ChangeKind.MODIFIED, true, List.of());

        assertTrue(new Diffe(List.of(binary)).analyzableJavaFiles().isEmpty());
    }
}
