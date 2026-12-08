package fr.reviewbot.application.port.out;

import fr.reviewbot.domain.model.ReviewConfig;

/** Port sortant : transformer le texte de {@code .reviewbot.yml} en configuration. Ne lève jamais d'exception. */
public interface ReviewConfigParser {

    /** Un texte invalide donne la configuration par défaut accompagnée d'une remarque. */
    ReviewConfig parse(String yaml);
}