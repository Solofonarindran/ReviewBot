package fr.reviewbot.application.port.out;

import fr.reviewbot.domain.model.ModalEnum;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** Port sortant : un outil qui lit des fichiers source Java (Checkstyle, PMD...) et signale des violations. */
public interface CodeChecker {

    /**
     * Une violation trouvée par l'outil.
     *
     * @param path     fichier, relatif au dossier analysé, avec des "/"
     * @param line     ligne concernée, 0 ou moins si la violation concerne tout le fichier
     * @param ruleId   nom de la règle de l'outil
     * @param message  explication
     * @param severity gravité
     * @param category catégorie
     */
    record Violation(String path, int line, String ruleId, String message, ModalEnum.Severity severity, ModalEnum.Category category) {

        public Violation {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(ruleId, "ruleId");
            Objects.requireNonNull(message, "message");
            Objects.requireNonNull(severity, "severity");
            Objects.requireNonNull(category, "category");
        }
    }

    /** L'outil, tel que nommé dans {@code .reviewbot.yml} : sert à l'activer ou le désactiver. */
    ModalEnum.Tool tool();

    /**
     * Analyse des fichiers sans jamais exécuter leur code.
     *
     * @param root  dossier qui contient les fichiers
     * @param paths fichiers à analyser, relatifs à {@code root}
     * @throws IOException si l'outil ne peut pas démarrer (configuration illisible) ou échoue
     */
    List<Violation> check(Path root, List<String> paths) throws IOException;
}

