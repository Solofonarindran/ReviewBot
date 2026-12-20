package fr.reviewbot.application.port.in;

import java.util.Optional;

/** Port entrant : vérifier que ReviewBot peut parler à un dépôt enregistré. */
public interface TestConnection {

    /**
     * Teste l'accès au dépôt avec son jeton.
     *
     * @return vide si le dépôt n'existe pas
     * @throws InterruptedException si le thread est interrompu pendant l'appel
     */
    Optional<ConnectionResult> test(long repositoryId) throws InterruptedException;
}