package fr.reviewbot.application.port.out;

import java.io.IOException;

/** Port sortant : publier un commentaire sur une pull request. */
public interface CommentPublisher {

    /**
     * Ajoute un commentaire à la discussion de la PR.
     *
     * @param body texte du commentaire, en Markdown
     * @return identifiant du commentaire chez la plateforme
     * @throws IOException          si la plateforme est injoignable, refuse l'accès ou répond d'une façon inattendue
     * @throws InterruptedException si le thread est interrompu pendant l'appel
     */
    String post(RepositoryAccess access, String prNumber, String body) throws IOException, InterruptedException;
}
