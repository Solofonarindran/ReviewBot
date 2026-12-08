package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.PullRequestSource;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.ModalEnum;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Envoie chaque appel à la source de la bonne plateforme. */
public final class PlatformRouter implements PullRequestSource {

    private final Map<ModalEnum.Platform, PullRequestSource> sources;

    public PlatformRouter(Map<ModalEnum.Platform, PullRequestSource> sources) {
        this.sources = Map.copyOf(sources);
    }

    @Override
    public String diff(RepositoryAccess access, String prNumber) throws IOException, InterruptedException {
        return sourceFor(access).diff(access, prNumber);
    }

    @Override
    public Optional<String> file(RepositoryAccess access, String path, String ref)
            throws IOException, InterruptedException {
        return sourceFor(access).file(access, path, ref);
    }

    /** @throws IllegalStateException si aucune source n'est configurée pour la plateforme */
    private PullRequestSource sourceFor(RepositoryAccess access) {
        Objects.requireNonNull(access, "access");
        PullRequestSource source = sources.get(access.platform());
        if (source == null) {
            throw new IllegalStateException("Plateforme non prise en charge : " + access.platform());
        }
        return source;
    }
}


