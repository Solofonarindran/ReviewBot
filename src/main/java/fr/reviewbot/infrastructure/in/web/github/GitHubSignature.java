package fr.reviewbot.infrastructure.in.web.github;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Signature des webhooks GitHub : en-tête X-Hub-Signature-256 = "sha256=" + HMAC-SHA256(secret, corps brut) en hexadécimal.
 * La comparaison se fait en temps constant, pour ne rien révéler par la durée de calcul.
 */
public final class GitHubSignature {

    private static final String PREFIX = "sha256=";

    private GitHubSignature() {
    }

    /** Signature attendue pour ce corps, en-tête compris ("sha256=..."). */
    public static String sign(String secret, byte[] body) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return PREFIX + HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponible", e);
        }
    }

    /** Vrai si l'en-tête reçu est exactement la signature de ce corps avec ce secret. */
    public static boolean matches(String secret, byte[] body, String receivedHeader) {
        if (secret.isEmpty() || !receivedHeader.startsWith(PREFIX)) {
            return false;
        }
        return MessageDigest.isEqual(
                sign(secret, body).getBytes(StandardCharsets.US_ASCII),
                receivedHeader.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }
}

