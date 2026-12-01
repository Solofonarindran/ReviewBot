package fr.reviewbot.application.port.out;

/** Port sortant : fabrique des secrets aléatoires. */
public interface SecretGenerator {
    /** Nouveau secret aléatoire, imprévisible. */
    String generate();
}
