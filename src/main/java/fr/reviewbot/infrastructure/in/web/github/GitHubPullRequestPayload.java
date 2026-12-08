package fr.reviewbot.infrastructure.in.web.github;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import fr.reviewbot.application.port.in.PullRequestEvent;
import fr.reviewbot.domain.model.ModalEnum;

import java.util.Optional;
import java.util.Set;

/**
 * Le morceau utile d'un événement "pull_request" de GitHub. Tout ce qui vient de l'extérieur peut manquer :
 * rien n'est supposé présent, {@link #toEvent()} décide si on peut s'en servir.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GitHubPullRequestPayload(
        String action,
        Integer number,
        @JsonProperty("pull_request") PullRequest pullRequest,
        Repo repository) {

    /** Actions qui demandent une (nouvelle) revue. */
    private static final Set<String> REVIEW_ACTIONS = Set.of("opened", "synchronize", "reopened", "ready_for_review");

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PullRequest(String title, User user, Ref head, Ref base, Boolean draft) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record User(String login) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Ref(String ref, String sha) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Repo(@JsonProperty("full_name") String fullName) {
    }

    /** Vrai si l'action de l'événement demande une revue (ouverture, nouveau commit, réouverture...). */
    public boolean asksForReview() {
        return action != null && REVIEW_ACTIONS.contains(action);
    }

    /** Vrai si la PR est encore un brouillon. */
    public boolean isDraft() {
        return pullRequest != null && Boolean.TRUE.equals(pullRequest.draft());
    }

    /** L'annonce prête à être traitée, ou vide s'il manque le dépôt, le numéro ou le commit. */
    public Optional<PullRequestEvent> toEvent() {
        if (number == null || repository == null || pullRequest == null || pullRequest.head() == null) {
            return Optional.empty();
        }
        var fullName = repository.fullName();
        var sha = pullRequest.head().sha();
        if (fullName == null || fullName.isBlank() || sha == null || sha.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new PullRequestEvent(
                ModalEnum.Platform.GITHUB,
                fullName,
                String.valueOf(number),
                pullRequest.title(),
                pullRequest.user() == null ? null : pullRequest.user().login(),
                pullRequest.head().ref(),
                pullRequest.base() == null ? null : pullRequest.base().ref(),
                sha));
    }
}
