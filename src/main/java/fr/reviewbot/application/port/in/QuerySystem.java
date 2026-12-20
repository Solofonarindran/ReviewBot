package fr.reviewbot.application.port.in;

/** Port entrant : consulter l'état du système. */
public interface QuerySystem {

    /** État actuel ; une base injoignable est signalée dans le résultat, pas par une exception. */
    SystemStatus status();
}
