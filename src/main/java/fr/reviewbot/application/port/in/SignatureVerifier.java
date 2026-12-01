package fr.reviewbot.application.port.in;

/**
 * Vérifie la signature d'une annonce de la plateforme.
 * L'adaptateur web la construit avec le contenu brut de la requête ; le service lui fournit le secret du dépôt.
 */
@FunctionalInterface
public interface SignatureVerifier {

    /** Vrai si la signature reçue correspond à ce secret (en clair). */
    boolean matches(String webhookSecret);
}

