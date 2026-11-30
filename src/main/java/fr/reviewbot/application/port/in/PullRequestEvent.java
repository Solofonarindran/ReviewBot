package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Unset;

import java.util.Objects;

/**
 * Une pull request à analyser, annoncée par une plateforme. Aucun champ n'est null : voir {@link Unset}.
 *
 * @param platform           plateforme d'où vient l'annonce (obligatoire)
 * @param repositoryFullName nom complet du dépôt, "owner/repo" (obligatoire)
 * @param prNumber           numéro de la PR (obligatoire)
 * @param title              titre de la PR
 * @param author             auteur de la PR
 * @param sourceBranch       branche source
 * @param targetBranch       branche cible
 * @param headCommitSha      commit à analyser (obligatoire)
 */
public record PullRequestEvent(
        ModalEnum.Platform platform,
        String repositoryFullName,
        String prNumber,
        String title,
        String author,
        String sourceBranch,
        String targetBranch,
        String headCommitSha) {

    public PullRequestEvent {
        Objects.requireNonNull(platform, "platform");
        if (repositoryFullName == null || repositoryFullName.isBlank()) {
            throw new IllegalArgumentException("repositoryFullName est obligatoire");
        }
        if (prNumber == null || prNumber.isBlank()) {
            throw new IllegalArgumentException("prNumber est obligatoire");
        }
        if (headCommitSha == null || headCommitSha.isBlank()) {
            throw new IllegalArgumentException("headCommitSha est obligatoire");
        }
        title = Unset.text(title);
        author = Unset.text(author);
        sourceBranch = Unset.text(sourceBranch);
        targetBranch = Unset.text(targetBranch);
    }
}