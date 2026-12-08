package fr.reviewbot.application.port.out;

import java.io.IOException;
import java.util.Optional;

/** Port sortant : lire une pull request sur la plateforme qui l'héberge. */
public interface PullRequestSource {

    /**
     * Le diff complet de la PR, au format unified.
     *
     * @throws IOException          si la plateforme est injoignable, refuse l'accès (401, 403), ne trouve pas la PR
     *                              ou renvoie une réponse inutilisable
     * @throws InterruptedException si le thread est interrompu pendant l'appel
     */
    String diff(RepositoryAccess access, String prNumber) throws IOException, InterruptedException;

    /**
     * Le contenu d'un fichier du dépôt à une version donnée.
     *
     * @return vide si le fichier n'existe pas à cette version
     * @throws IOException          si la plateforme est injoignable, refuse l'accès ou renvoie une réponse inutilisable
     * @throws InterruptedException si le thread est interrompu pendant l'appel
     */
    Optional<String> file(RepositoryAccess access, String path, String ref) throws IOException, InterruptedException;
}

