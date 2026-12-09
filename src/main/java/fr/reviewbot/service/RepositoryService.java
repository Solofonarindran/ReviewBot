package fr.reviewbot.service;

import fr.reviewbot.application.port.in.ManageRepositories;
import fr.reviewbot.application.port.in.RegisterCommand;
import fr.reviewbot.application.port.in.RegisterResult;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.SecretCipher;
import fr.reviewbot.application.port.out.SecretGenerator;
import fr.reviewbot.domain.model.Repository;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Gestion des dépôts surveillés : les jetons et les secrets ne sont stockés que chiffrés. */
public final class RepositoryService implements ManageRepositories {

    private final RepositoryStore repositories;
    private final SecretCipher cipher;
    private final SecretGenerator secrets;

    public RepositoryService(RepositoryStore repositories, SecretCipher cipher, SecretGenerator secrets) {
        this.repositories = Objects.requireNonNull(repositories, "repositories");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.secrets = Objects.requireNonNull(secrets, "secrets");
    }

    @Override
    public RegisterResult register(RegisterCommand command) {
        var existing = repositories.findByPlatformAndFullName(command.platform(), command.fullName());
        if (existing.isPresent()) {
            return new RegisterResult.AlreadyRegistered(existing.get());
        }
        var generated = command.webhookSecret().isEmpty() ? secrets.generate() : "";
        var webhookSecret = generated.isEmpty() ? command.webhookSecret() : generated;
        var saved = repositories.save(Repository.create(
                command.platform(),
                command.fullName(),
                command.cloneUrl(),
                encryptIfPresent(command.apiToken()),
                cipher.encrypt(webhookSecret)));
        return new RegisterResult.Created(saved, generated);
    }

    @Override
    public List<Repository> list() {
        return repositories.findAll();
    }

    @Override
    public Optional<Repository> find(long id) {
        return repositories.findById(id);
    }

    @Override
    public Optional<Repository> setEnabled(long id, boolean enabled) {
        return repositories.findById(id).map(r -> repositories.save(new Repository(
                r.id(), r.platform(), r.fullName(), r.cloneUrl(), r.apiTokenEncrypted(),
                r.webhookSecretEncrypted(), enabled, r.created(), r.updatedAt())));
    }

    @Override
    public boolean delete(long id) {
        if (repositories.findById(id).isEmpty()) {
            return false;
        }
        repositories.deleteById(id);
        return true;
    }

    private String encryptIfPresent(String clearText) {
        return clearText.isEmpty() ? "" : cipher.encrypt(clearText);
    }
}
