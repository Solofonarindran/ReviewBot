package fr.reviewbot.infrastructure.out.crypto;

import fr.reviewbot.application.port.out.SecretGenerator;

import java.security.SecureRandom;
import java.util.HexFormat;

/** Secrets de 256 bits tirés avec SecureRandom, écrits en hexadécimal (64 caractères). */
public final class RandomSecretGenerator implements SecretGenerator {

    private final SecureRandom random = new SecureRandom();

    @Override
    public String generate() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}