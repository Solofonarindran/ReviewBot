package fr.reviewbot.infrastructure.out.crypto;

import fr.reviewbot.application.port.out.SecretCipher;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

/**
 * Chiffre les secrets avec AES-256-GCM. La clé est dérivée (SHA-256) d'une phrase secrète.
 * Format stocké : Base64( IV de 12 octets + texte chiffré + étiquette d'authentification ).
 * Un IV neuf est tiré au hasard à chaque chiffrement : deux chiffrements du même texte diffèrent.
 */
public final class AesGcmSecretCipher implements SecretCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public AesGcmSecretCipher(String passphrase) {
        Objects.requireNonNull(passphrase, "passphrase");
        if (passphrase.isBlank()) {
            throw new IllegalArgumentException("La phrase secrète ne peut pas être vide");
        }
        this.key = new SecretKeySpec(sha256(passphrase), "AES");
    }

    @Override
    public String encrypt(String clearText) {
        Objects.requireNonNull(clearText, "clearText");
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(clearText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Chiffrement impossible", e);
        }
    }

    @Override
    public String decrypt(String encrypted) {
        Objects.requireNonNull(encrypted, "encrypted");
        try {
            byte[] all = Base64.getDecoder().decode(encrypted);
            if (all.length <= IV_BYTES) {
                throw new IllegalArgumentException("Texte chiffré trop court");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
            return new String(cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Déchiffrement impossible : mauvaise clé ou texte modifié", e);
        }
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }
}
