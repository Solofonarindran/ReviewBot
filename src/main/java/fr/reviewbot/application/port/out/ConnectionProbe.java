package fr.reviewbot.application.port.out;

import java.io.IOException;

/** Port sortant : vérifier qu'un dépôt est joignable avec son jeton. */
public interface ConnectionProbe {

    /**
     * @throws IOException          si la plateforme n'est pas prise en charge, est injoignable, refuse le jeton
     *                              ou ne trouve pas le dépôt
     * @throws InterruptedException si le thread est interrompu pendant l'appel
     */
    void probe(RepositoryAccess access) throws IOException, InterruptedException;
}
