package fr.reviewbot.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * L'ensemble des modifications d'une pull request.
 *
 * @param files fichiers modifiés (les fichiers supprimés y figurent aussi)
 */
public record Diffe(List<FileDiff> files) {

    public Diffe {
        files = List.copyOf(files);
    }

    /** Diff sans aucune modification. */
    public static Diffe empty() {
        return new Diffe(List.of());
    }

    public Optional<FileDiff> file(String path) {
        return files.stream().filter(f -> f.path().equals(path)).findFirst();
    }

    /** Vrai si cette ligne de ce fichier (nouvelle version) a été ajoutée ou modifiée par la PR. */
    public boolean isChanged(String path, int line) {
        return file(path).map(f -> f.addsLine(line)).orElse(false);
    }

    /** Fichiers Java encore présents après la PR : ce sont ceux qu'on analyse. */
    public List<FileDiff> analyzableJavaFiles() {
        return files.stream()
                .filter(f -> f.isJava() && !f.binary() && f.kind() != ModalEnum.ChangeKind.DELETED)
                .toList();
    }

    /** Nombre total de lignes ajoutées ou modifiées. */
    public int addedLineCount() {
        return files.stream().mapToInt(f -> f.addedLines().size()).sum();
    }

    /** Diff privé des fichiers dont le chemin satisfait le critère (par exemple les fichiers exclus). */
    public Diffe without(Predicate<String> excludedPath) {
        return new Diffe(files.stream().filter(f -> !excludedPath.test(f.path())).toList());
    }
}
