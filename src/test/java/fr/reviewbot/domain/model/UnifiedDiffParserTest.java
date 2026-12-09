package fr.reviewbot.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class UnifiedDiffParserTest {

    private static final String MODIFIED = """
            diff --git a/src/main/java/A.java b/src/main/java/A.java
            index 111..222 100644
            --- a/src/main/java/A.java
            +++ b/src/main/java/A.java
            @@ -1,4 +1,5 @@
             package a;
            +import java.util.List;
             class A {
            -    int x;
            +    int y;
             }
            @@ -20,2 +21,3 @@
             void f() {
            +    g();
             }
            """;

    @Test
    void emptyTextGivesEmptyDiff() {
        assertTrue(UnifiedDiffParser.parse("").files().isEmpty());
    }

    @Test
    void nullIsRejected() {
        assertThrows(NullPointerException.class, () -> UnifiedDiffParser.parse(null));
    }

    @Test
    void parsesAModifiedFileAndItsAddedLines() {
        Diffe diffe = UnifiedDiffParser.parse(MODIFIED);

        assertEquals(1, diffe.files().size());
        FileDiff file = diffe.files().getFirst();
        assertEquals("src/main/java/A.java", file.path());
        assertEquals(ModalEnum.ChangeKind.MODIFIED, file.kind());
        assertEquals(2, file.hunks().size());
        assertEquals(Set.of(2, 4, 22), file.addedLines());
        assertEquals(3, diffe.addedLineCount());
    }

    @Test
    void knowsWhichLinesAreChanged() {
        Diffe diffe = UnifiedDiffParser.parse(MODIFIED);

        assertTrue(diffe.isChanged("src/main/java/A.java", 2));
        assertFalse(diffe.isChanged("src/main/java/A.java", 3));
        assertFalse(diffe.isChanged("src/main/java/B.java", 2));
    }

    @Test
    void hunkRecordsItsPositionInTheNewFile() {
        Hunk hunk = UnifiedDiffParser.parse(MODIFIED).files().getFirst().hunks().get(1);

        assertEquals(21, hunk.newStart());
        assertEquals(3, hunk.newCount());
    }

    @Test
    void parsesAnAddedFile() {
        Diffe diff = UnifiedDiffParser.parse("""
                diff --git a/B.java b/B.java
                new file mode 100644
                index 0000000..333
                --- /dev/null
                +++ b/B.java
                @@ -0,0 +1,2 @@
                +class B {
                +}
                """);

        FileDiff file = diff.files().getFirst();
        assertEquals(ModalEnum.ChangeKind.ADDED, file.kind());
        assertEquals("B.java", file.path());
        assertEquals(Set.of(1, 2), file.addedLines());
    }

    @Test
    void parsesADeletedFileUnderItsOldPath() {
        Diffe diff = UnifiedDiffParser.parse("""
                diff --git a/C.java b/C.java
                deleted file mode 100644
                index 444..0000000
                --- a/C.java
                +++ /dev/null
                @@ -1,2 +0,0 @@
                -class C {
                -}
                """);

        FileDiff file = diff.files().getFirst();
        assertEquals(ModalEnum.ChangeKind.DELETED, file.kind());
        assertEquals("C.java", file.path());
        assertTrue(file.addedLines().isEmpty());
        assertTrue(diff.analyzableJavaFiles().isEmpty());
    }

    @Test
    void parsesARename() {
        Diffe diff = UnifiedDiffParser.parse("""
                diff --git a/Old.java b/New.java
                similarity index 90%
                rename from Old.java
                rename to New.java
                index 1..2 100644
                --- a/Old.java
                +++ b/New.java
                @@ -1,1 +1,1 @@
                -class Old {}
                +class New {}
                """);

        FileDiff file = diff.files().getFirst();
        assertEquals(ModalEnum.ChangeKind.RENAMED, file.kind());
        assertEquals("New.java", file.path());
        assertEquals("Old.java", file.oldPath());
        assertEquals(Set.of(1), file.addedLines());
    }

    @Test
    void parsesABinaryFile() {
        Diffe diff = UnifiedDiffParser.parse("""
                diff --git a/logo.png b/logo.png
                new file mode 100644
                index 0000000..555
                Binary files /dev/null and b/logo.png differ
                """);

        FileDiff file = diff.files().getFirst();
        assertTrue(file.binary());
        assertTrue(file.hunks().isEmpty());
    }

    @Test
    void aRemovedLineThatLooksLikeAFileHeaderIsNotMisread() {
        var diff = UnifiedDiffParser.parse("""
                diff --git a/D.java b/D.java
                --- a/D.java
                +++ b/D.java
                @@ -1,3 +1,2 @@
                 a
                --- b
                 c
                diff --git a/E.java b/E.java
                --- a/E.java
                +++ b/E.java
                @@ -1,1 +1,2 @@
                 x
                +y
                """);

        assertEquals(2, diff.files().size());
        assertEquals("D.java", diff.files().get(0).path());
        assertEquals(Set.of(2), diff.files().get(1).addedLines());
    }

    @Test
    void noNewlineMarkerIsNotCounted() {
        var diff = UnifiedDiffParser.parse("""
                diff --git a/F.java b/F.java
                --- a/F.java
                +++ b/F.java
                @@ -1,1 +1,2 @@
                 a
                +b
                \\ No newline at end of file
                """);

        assertEquals(Set.of(2), diff.files().getFirst().addedLines());
    }

    @Test
    void windowsLineEndingsAreAccepted() {
        String crlf = MODIFIED.replace("\n", "\r\n");

        assertEquals(Set.of(2, 4, 22), UnifiedDiffParser.parse(crlf).files().getFirst().addedLines());
    }

    @Test
    void hunkHeaderWithoutCountMeansOneLine() {
        var diff = UnifiedDiffParser.parse("""
                diff --git a/G.java b/G.java
                --- a/G.java
                +++ b/G.java
                @@ -3 +3 @@
                -old
                +new
                """);

        assertEquals(Set.of(3), diff.files().getFirst().addedLines());
    }

    @Test
    void onlyJavaFilesAreAnalyzable() {
        var diff = UnifiedDiffParser.parse("""
                diff --git a/H.java b/H.java
                --- a/H.java
                +++ b/H.java
                @@ -1 +1 @@
                -a
                +b
                diff --git a/README.md b/README.md
                --- a/README.md
                +++ b/README.md
                @@ -1 +1 @@
                -a
                +b
                """);

        List<String> paths = diff.analyzableJavaFiles().stream().map(FileDiff::path).toList();
        assertEquals(List.of("H.java"), paths);
    }

    @Test
    void withoutRemovesMatchingFiles() {
        var diff = UnifiedDiffParser.parse(MODIFIED);

        assertTrue(diff.without(p -> p.endsWith("A.java")).files().isEmpty());
        assertEquals(1, diff.without(p -> false).files().size());
    }
}
