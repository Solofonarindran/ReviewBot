package fr.reviewbot.infrastructure.in.web.dto;

import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Repository;

import java.time.Instant;

/** Un dépôt vu de l'extérieur : jamais le jeton ni le secret, même chiffrés. */
public record RepositoryResponse(
        long id,
        ModalEnum.Platform platform,
        String fullName,
        String cloneUrl,
        boolean enabled,
        boolean hasApiToken,
        Instant createdAt,
        Instant updatedAt) {

    public static RepositoryResponse from(Repository r) {
        return new RepositoryResponse(r.id(), r.platform(), r.fullName(), r.cloneUrl(), r.enabled(),
                !r.apiTokenEncrypted().isEmpty(), r.created(), r.updatedAt());
    }
}