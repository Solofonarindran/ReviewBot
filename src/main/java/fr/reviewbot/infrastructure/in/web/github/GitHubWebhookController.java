package fr.reviewbot.infrastructure.in.web.github;

import fr.reviewbot.application.port.in.ReceivePullRequest;
import fr.reviewbot.application.port.in.WebhookOutcome;
import fr.reviewbot.infrastructure.in.web.dto.WebhookResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

import java.sql.SQLException;
import java.util.Objects;

/**
 * Point d'entrée des webhooks GitHub (événement "pull_request", contenu JSON).
 * Le corps est lu en octets bruts : la signature se calcule sur ces octets exacts, avant tout traitement.
 */
@RestController
@RequestMapping("/api/webhooks")
@Tag(name = "Webhooks", description = "Appelés par les plateformes Git, pas par les utilisateurs")
public final class GitHubWebhookController {

    private final ReceivePullRequest receive;
    private final JsonMapper mapper;

    public GitHubWebhookController(ReceivePullRequest receive, JsonMapper mapper) {
        this.receive = Objects.requireNonNull(receive, "receive");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @PostMapping(value = "/github", consumes = "application/json")
    @Operation(summary = "Webhook GitHub",
            description = "Dans GitHub : Settings > Webhooks, content type application/json, événement "
                    + "« Pull requests », secret = celui du dépôt. La signature X-Hub-Signature-256 est obligatoire.")
    public ResponseEntity<WebhookResponse> receive(
            @RequestHeader("X-GitHub-Event") String event,
            @RequestHeader(name = "X-Hub-Signature-256", defaultValue = "") String signature,
            @RequestBody byte[] body) {
        if ("ping".equals(event)) {
            return reply(HttpStatus.OK, WebhookResponse.of("ignored", "pong"));
        }
        if (!"pull_request".equals(event)) {
            return reply(HttpStatus.OK, WebhookResponse.of("ignored", "Événement ignoré : " + event));
        }
        GitHubPullRequestPayload payload;
        try {
            payload = mapper.readValue(body, GitHubPullRequestPayload.class);
        } catch (RuntimeException e) {
            return reply(HttpStatus.BAD_REQUEST, WebhookResponse.of("invalid-payload", "JSON illisible"));
        }
        if (!payload.asksForReview()) {
            return reply(HttpStatus.OK, WebhookResponse.of("ignored", "Action sans revue : " + payload.action()));
        }
        if (payload.isDraft()) {
            return reply(HttpStatus.OK, WebhookResponse.of("ignored", "PR en brouillon"));
        }
        var announced = payload.toEvent();
        return announced.map(pullRequestEvent -> {
            try {
                return switch (receive.receive(pullRequestEvent, secret -> GitHubSignature.matches(secret, body, signature))) {
                    case WebhookOutcome.Queued queued -> reply(HttpStatus.ACCEPTED,
                            WebhookResponse.of("queued", "Revue mise en file", queued.reviewId()));
                    case WebhookOutcome.Duplicate duplicate -> reply(HttpStatus.OK,
                            WebhookResponse.of("duplicate", "Cette PR est déjà connue à ce commit", duplicate.reviewId()));
                    case WebhookOutcome.UnknownRepository ignored -> reply(HttpStatus.NOT_FOUND,
                            WebhookResponse.of("unknown-repository", "Aucun dépôt enregistré ne correspond"));
                    case WebhookOutcome.InvalidSignature ignored -> reply(HttpStatus.UNAUTHORIZED,
                            WebhookResponse.of("invalid-signature", "Signature invalide"));
                    case WebhookOutcome.RepositoryDisabled ignored -> reply(HttpStatus.OK,
                            WebhookResponse.of("ignored", "Dépôt désactivé"));
                };
            } catch (SQLException | InterruptedException e) {
                throw new RuntimeException(e);
            }
        }).orElseGet(() -> reply(HttpStatus.BAD_REQUEST,
                WebhookResponse.of("invalid-payload", "Dépôt, numéro ou commit manquant")));
    }

    private static ResponseEntity<WebhookResponse> reply(HttpStatus status, WebhookResponse body) {
        return ResponseEntity.status(status).body(body);
    }
}

