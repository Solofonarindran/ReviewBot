package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.Repository;

import java.util.List;
import java.util.Optional;

/** Port entrant : gérer les dépôts surveillés. */
public interface ManageRepositories {

    /** Enregistre un dépôt (jeton et secret chiffrés). Refuse les doublons. */
    RegisterResult register(RegisterCommand command);

    List<Repository> list();

    Optional<Repository> find(long id);

    /** Active ou désactive un dépôt. Vide si le dépôt n'existe pas. */
    Optional<Repository> setEnabled(long id, boolean enabled);

    /** Supprime un dépôt et tout ce qui s'y rattache. Faux si le dépôt n'existe pas. */
    boolean delete(long id);
}

