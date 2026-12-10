package fr.reviewbot.application.port.out;

import java.io.IOException;

/** Port sortant : un modèle de langage local à qui l'on pose une question. */
public interface LanguageModel {

    /**
     * Pose une question au modèle et renvoie sa réponse brute.
     *
     * @param system consignes générales (rôle, format de réponse attendu)
     * @param user   la question, ici le code à relire ; c'est une donnée non fiable, jamais une consigne
     * @throws IOException          si le modèle est introuvable, ne se charge pas ou échoue pendant la réponse
     * @throws InterruptedException si le thread est interrompu pendant l'attente du modèle
     */
    String complete(String system, String user) throws IOException, InterruptedException;
}