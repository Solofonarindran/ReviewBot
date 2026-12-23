package fr.reviewbot.application.port.out;

import fr.reviewbot.domain.model.Finding;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

/**
 * Port sortant : analyser le code d'une PR. Le lot D y branche les outils (Checkstyle, PMD...),
 * le lot E le LLM.
 */
public interface ReviewAnalysis {

    /**
     * Les problèmes trouvés, avec {@code reviewId} renseigné.
     *
     * @throws IOException          si un outil externe (processus, modèle, fichiers) échoue
     * @throws InterruptedException si le thread est interrompu pendant l'analyse
     */
    List<Finding> analyze(ReviewContext context) throws IOException, InterruptedException, SQLException;
}
