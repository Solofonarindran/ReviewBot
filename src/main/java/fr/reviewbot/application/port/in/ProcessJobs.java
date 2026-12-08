package fr.reviewbot.application.port.in;

import java.io.IOException;
import java.sql.SQLException;

/** Port entrant : traiter la prochaine tâche de la file d'attente. */
public interface ProcessJobs {

    /**
     * Prend la prochaine tâche disponible et la traite jusqu'au bout.
     *
     * <p>Les échecs de la plateforme (GitHub injoignable, jeton refusé...) ne sortent pas d'ici : ils sont notés
     * sur la tâche, qui est remise en file ou marquée en échec.
     *
     * @param workerName nom du worker (écrit dans le verrou de la tâche)
     * @return vrai si une tâche a été traitée, faux si la file était vide
     * @throws SQLException         si la base de données est inaccessible ou refuse l'opération
     * @throws InterruptedException si le worker est arrêté pendant un appel réseau ; la tâche reste verrouillée et
     *                              sera reprise à l'expiration du verrou
     */
    boolean runNext(String workerName) throws SQLException, InterruptedException, IOException;
}
