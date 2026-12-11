package fr.reviewbot.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lit un diff au format "unified" (celui de git et de GitHub).
 *
 * <p>Chaque zone commence par {@code @@ -ancien,n +nouveau,m @@}. Le parseur compte les lignes annoncées par
 * cet en-tête au lieu de deviner la fin d'une zone au contenu : une ligne supprimée qui commence par
 * {@code -- } ne peut ainsi pas être prise pour un en-tête de fichier.
 */
public final class UnifiedDiffParser {

    private static final Pattern FILE_HEADER = Pattern.compile("^diff --git (.+) b/(.+)$");
    private static final Pattern HUNK_HEADER = Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@.*$");

    private UnifiedDiffParser() {
    }

    public static Diffe parse(String text) {
        Objects.requireNonNull(text, "text");
        var state = new State();
        for (var raw : text.split("\n", -1)) {
            state.accept(raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw);
        }
        return new Diffe(state.finish());
    }

    /** État de la lecture : on construit un fichier à la fois, une zone à la fois. */
    private static final class State {

        private final List<FileDiff> done = new ArrayList<>();
        private FileBuilder file;
        private HunkBuilder hunk;

        void accept(String line) {
            if (hunk != null && hunk.wantsMoreLines()) {
                hunk.accept(line);
                return;
            }
            closeHunk();
            Matcher header = FILE_HEADER.matcher(line);
            if (header.matches()) {
                closeFile();
                file = new FileBuilder(stripPrefix(header.group(1)), header.group(2));
                return;
            }
            if (file == null) {
                return;
            }
            Matcher hunkHeader = HUNK_HEADER.matcher(line);
            if (hunkHeader.matches()) {
                hunk = new HunkBuilder(
                        Integer.parseInt(hunkHeader.group(1)), count(hunkHeader.group(2)),
                        Integer.parseInt(hunkHeader.group(3)), count(hunkHeader.group(4)));
                return;
            }
            file.acceptHeaderLine(line);
        }

        List<FileDiff> finish() {
            closeHunk();
            closeFile();
            return done;
        }

        private void closeHunk() {
            if (hunk != null && file != null) {
                file.hunks.add(hunk.build());
            }
            hunk = null;
        }

        private void closeFile() {
            if (file != null) {
                done.add(file.build());
            }
            file = null;
        }

        private static int count(String group) {
            return group == null ? 1 : Integer.parseInt(group);
        }

        private static String stripPrefix(String path) {
            return unquote(path.startsWith("a/") ? path.substring(2) : path);
        }
    }

    private static String unquote(String path) {
        return path.length() >= 2 && path.startsWith("\"") && path.endsWith("\"")
                ? path.substring(1, path.length() - 1) : path;
    }

    private static final class FileBuilder {

        private String oldPath;
        private String newPath;
        private ModalEnum.ChangeKind kind = ModalEnum.ChangeKind.MODIFIED;
        private boolean binary;
        private final List<Hunk> hunks = new ArrayList<>();

        FileBuilder(String oldPath, String newPath) {
            this.oldPath = oldPath;
            this.newPath = unquote(newPath);
        }

        void acceptHeaderLine(String line) {
//            var stater
//            switch (line) {
//                case
//            }
            if (line.startsWith("new file mode")) {
                kind = ModalEnum.ChangeKind.ADDED;
            } else if (line.startsWith("deleted file mode")) {
                kind = ModalEnum.ChangeKind.DELETED;
            } else if (line.startsWith("rename from ")) {
                kind = ModalEnum.ChangeKind.RENAMED;
                oldPath = unquote(line.substring("rename from ".length()));
            } else if (line.startsWith("rename to ")) {
                kind = ModalEnum.ChangeKind.RENAMED;
                newPath = unquote(line.substring("rename to ".length()));
            } else if (line.startsWith("Binary files ") || line.startsWith("GIT binary patch")) {
                binary = true;
            } else if (line.startsWith("+++ b/")) {
                newPath = unquote(line.substring("+++ b/".length()));
            }
        }

        FileDiff build() {
            String path = kind == ModalEnum.ChangeKind.DELETED ? oldPath : newPath;
            return new FileDiff(path, oldPath, kind, binary, hunks);
        }
    }

    private static final class HunkBuilder {

        private final int newStart;
        private final int newCount;
        private int oldRemaining;
        private int newRemaining;
        private int nextNewLine;
        private final List<Integer> added = new ArrayList<>();
        private final List<String> newLines = new ArrayList<>();

        HunkBuilder(int oldStart, int oldCount, int newStart, int newCount) {
            this.newStart = newStart;
            this.newCount = newCount;
            this.oldRemaining = oldCount;
            this.newRemaining = newCount;
            this.nextNewLine = newStart;
        }

        boolean wantsMoreLines() {
            return oldRemaining > 0 || newRemaining > 0;
        }

        void accept(String line) {
            if (line.startsWith("+")) {
                added.add(nextNewLine++);
                newRemaining--;
            } else if (line.startsWith("-")) {
                oldRemaining--;
            } else if (line.startsWith("\\")) {
                // "\ No newline at end of file" : ne compte pour aucune ligne
                return;
            } else {
                nextNewLine++;
                newLines.add(line.isEmpty() ? "" : line.substring(1));
                oldRemaining--;
                newRemaining--;
            }
        }

        Hunk build() {
            return new Hunk(newStart, newCount, added);
        }
    }
}
