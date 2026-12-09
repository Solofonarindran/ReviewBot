package fr.reviewbot.infrastructure.out.crypto;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class AesGcmSecretCipherTest {

    private final AesGcmSecretCipher cipher = new AesGcmSecretCipher("une phrase secrète de test");

    @Test
    void decryptGivesBackTheClearText() {
        assertEquals("ghp_abcDEF123", cipher.decrypt(cipher.encrypt("ghp_abcDEF123")));
    }

    @Test
    void accentsAndEmptyTextSurviveTheRoundTrip() {
        assertEquals("clé secrète é€", cipher.decrypt(cipher.encrypt("clé secrète é€")));
        assertEquals("", cipher.decrypt(cipher.encrypt("")));
    }

    @Test
    void encryptedTextDoesNotContainTheClearText() {
        assertFalse(cipher.encrypt("ghp_abcDEF123").contains("ghp_abcDEF123"));
    }

    @Test
    void sameTextEncryptedTwiceGivesDifferentResults() {
        assertNotEquals(cipher.encrypt("secret"), cipher.encrypt("secret"));
    }

    @Test
    void anotherKeyCannotDecrypt() {
        AesGcmSecretCipher other = new AesGcmSecretCipher("une autre phrase");
        assertThrows(IllegalStateException.class, () -> other.decrypt(cipher.encrypt("secret")));
    }

    @Test
    void tamperedTextIsRejected() {
        byte[] bytes = Base64.getDecoder().decode(cipher.encrypt("secret"));
        bytes[bytes.length - 1] ^= 1;
        String tampered = Base64.getEncoder().encodeToString(bytes);

        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered));
    }

    @Test
    void tooShortTextIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> cipher.decrypt("AAAA"));
    }

    @Test
    void blankPassphraseIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new AesGcmSecretCipher("  "));
        assertThrows(NullPointerException.class, () -> new AesGcmSecretCipher(null));
    }

    @Test
    void generatedSecretsAreLongAndDifferent() {
        RandomSecretGenerator generator = new RandomSecretGenerator();
        String first = generator.generate();

        assertEquals(64, first.length());
        assertNotEquals(first, generator.generate());
    }
}