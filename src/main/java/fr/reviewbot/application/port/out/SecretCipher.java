package fr.reviewbot.application.port.out;

/** Port sortant : chiffrement des secrets (jetons d'accès, secrets de webhook) avant de les stocker. */
public interface SecretCipher {

    String encrypt(String clearText);

    String decrypt(String encrypted);
}

