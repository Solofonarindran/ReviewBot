package fr.reviewbot.application.port.out;

import java.io.IOException;

/** Port sortant : récupérer le code d'un dépôt à une version précise. */
public interface RepositoryCloner {

    /**
     * Copie le dépôt à la version {@code commitSha} dans un dossier temporaire. L'appelant doit fermer le résultat.
     *
     * @param access    plateforme, dépôt et jeton (en clair)
     * @param cloneUrl  adresse de clonage du dépôt
     * @param commitSha version voulue (7 à 64 caractères hexadécimaux)
     * @throws IOException          si l'adresse ou la version est refusée, si git est absent, injoignable,
     *                              refuse l'accès ou dépasse son temps
     * @throws InterruptedException si le thread est interrompu pendant la copie
     */
    Checkout checkout(RepositoryAccess access, String cloneUrl, String commitSha)
            throws IOException, InterruptedException;
}