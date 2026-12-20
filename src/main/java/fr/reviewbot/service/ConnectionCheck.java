package fr.reviewbot.service;

import fr.reviewbot.application.port.in.ConnectionResult;
import fr.reviewbot.application.port.in.TestConnection;
import fr.reviewbot.application.port.out.ConnectionProbe;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.SecretCipher;
import fr.reviewbot.domain.model.Repository;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/** Teste l'accès à un dépôt enregistré avec son jeton (déchiffré le temps de l'appel). */
public final class ConnectionCheck implements TestConnection {

    private final RepositoryStore repositories;
    private final SecretCipher cipher;
    private final ConnectionProbe probe;

    public ConnectionCheck(RepositoryStore repositories, SecretCipher cipher, ConnectionProbe probe) {
        this.repositories = Objects.requireNonNull(repositories, "repositories");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.probe = Objects.requireNonNull(probe, "probe");
    }

    @Override
    public Optional<ConnectionResult> test(long repositoryId) throws InterruptedException {
        Optional<Repository> found = repositories.findById(repositoryId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(check(found.get()));
    }

    private ConnectionResult check(Repository repository) throws InterruptedException {
        boolean hasToken = !repository.apiTokenEncrypted().isEmpty();
        String token = hasToken ? cipher.decrypt(repository.apiTokenEncrypted()) : "";
        var access = new RepositoryAccess(repository.platform(), repository.fullName(), token);
        try {
            probe.probe(access);
        } catch (IOException e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return new ConnectionResult(false, detail);
        }
        return new ConnectionResult(true, "Connexion réussie à " + repository.fullName()
                + (hasToken ? "" : " (sans jeton : accès public seulement)"));
    }
}
