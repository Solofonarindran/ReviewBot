package fr.reviewbot.infrastructure.in.web.github;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parcours complet par le vrai serveur HTTP : validation, erreurs, webhook signé, OpenAPI.
 * Ces tests ne sont pas annulés à la fin (le serveur tourne dans un autre thread) :
 * chaque test supprime le dépôt qu'il a créé, ce qui supprime aussi ses revues et ses tâches.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ApiEndToEndTest {

    private static final Pattern ID = Pattern.compile("\"id\":(\\d+)");
    private static final Pattern SECRET = Pattern.compile("\"webhookSecret\":\"([0-9a-f]{64})\"");

    @Value("${local.server.port}")
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private long createdRepositoryId = -1;

    @AfterEach
    void deleteCreatedRepository() throws Exception {
        if (createdRepositoryId > 0) {
            send("DELETE", "/api/repositories/" + createdRepositoryId, null);
        }
    }

    private HttpResponse<String> send(String method, String path, String json, String... headers) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        for (int i = 0; i < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        builder.method(method, json == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String registerJson(String fullName) {
        return "{\"platform\":\"GITHUB\",\"fullName\":\"" + fullName
                + "\",\"cloneUrl\":\"https://github.com/" + fullName + ".git\",\"apiToken\":\"ghp_x\"}";
    }

    private static String find(Pattern pattern, String body) {
        var matcher = pattern.matcher(body);
        assertTrue(matcher.find(), "introuvable dans : " + body);
        return matcher.group(1);
    }

    private static String pullRequest(String fullName, String sha) {
        return "{\"action\":\"opened\",\"number\":42,\"pull_request\":{\"title\":\"Titre\","
                + "\"user\":{\"login\":\"alice\"},\"head\":{\"ref\":\"feat\",\"sha\":\"" + sha + "\"},"
                + "\"base\":{\"ref\":\"main\"},\"draft\":false},\"repository\":{\"full_name\":\"" + fullName + "\"}}";
    }

    @Test
    void registerThenReceiveSignedWebhookThenReadTheReview() throws Exception {
        var fullName = "e2e/" + UUID.randomUUID();
        var registered = send("POST", "/api/repositories", registerJson(fullName));
        assertEquals(201, registered.statusCode(), registered.body());
        createdRepositoryId = Long.parseLong(find(ID, registered.body()));
        var secret = find(SECRET, registered.body());
        assertTrue(!registered.body().contains("ghp_x"), "le jeton ne doit jamais ressortir");

        var body = pullRequest(fullName, "sha-e2e-1");
        var signature = GitHubSignature.sign(secret, body.getBytes(StandardCharsets.UTF_8));
        var accepted = send("POST", "/api/webhooks/github", body,
                "X-GitHub-Event", "pull_request", "X-Hub-Signature-256", signature);
        assertEquals(202, accepted.statusCode(), accepted.body());
        var reviewId = find(Pattern.compile("\"reviewId\":(\\d+)"), accepted.body());

        var again = send("POST", "/api/webhooks/github", body,
                "X-GitHub-Event", "pull_request", "X-Hub-Signature-256", signature);
        assertEquals(200, again.statusCode());
        assertTrue(again.body().contains("duplicate"));

        var list = send("GET", "/api/reviews?repositoryId=" + createdRepositoryId, null);
        assertEquals(200, list.statusCode());
        assertTrue(list.body().contains("\"prNumber\":\"42\""), list.body());
        assertTrue(!list.body().contains("startedAt"), "les dates non renseignées ne sortent pas");

        var detail = send("GET", "/api/reviews/" + reviewId, null);
        assertEquals(200, detail.statusCode());
        assertTrue(detail.body().contains("\"headCommitSha\":\"sha-e2e-1\""), detail.body());

        var findings = send("GET", "/api/reviews/" + reviewId + "/findings?severity=BLOCKING&inDiffOnly=true", null);
        assertEquals(200, findings.statusCode());
        assertEquals("[]", findings.body());
    }

    @Test
    void webhookWithBadOrMissingSignatureIsRefused() throws Exception {
        var fullName = "e2e/" + UUID.randomUUID();
        var registered = send("POST", "/api/repositories", registerJson(fullName));
        createdRepositoryId = Long.parseLong(find(ID, registered.body()));
        var body = pullRequest(fullName, "sha-e2e-2");

        var wrong = send("POST", "/api/webhooks/github", body,
                "X-GitHub-Event", "pull_request", "X-Hub-Signature-256", "sha256=" + "0".repeat(64));
        var missing = send("POST", "/api/webhooks/github", body, "X-GitHub-Event", "pull_request");
        var noEvent = send("POST", "/api/webhooks/github", body);

        assertEquals(401, wrong.statusCode());
        assertEquals(401, missing.statusCode());
        assertEquals(400, noEvent.statusCode());
        var reviews = send("GET", "/api/reviews?repositoryId=" + createdRepositoryId, null);
        assertTrue(reviews.body().contains("\"items\":[]"), reviews.body());
    }

    @Test
    void invalidRegistrationsAreRejectedWithTheListOfProblems() throws Exception {
        var response = send("POST", "/api/repositories",
                "{\"fullName\":\"pas-un-nom\",\"cloneUrl\":\"http://exemple.fr/x.git\"}");

        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains("\"errors\""), response.body());
        assertTrue(response.body().contains("platform"), response.body());
        assertTrue(response.body().contains("fullName"), response.body());
        assertTrue(response.body().contains("cloneUrl"), response.body());
    }

    @Test
    void unreadableOrUnknownValuesAreBadRequests() throws Exception {
        assertEquals(400, send("POST", "/api/repositories", "{pas du json").statusCode());
        assertEquals(400, send("POST", "/api/repositories",
                "{\"platform\":\"NOPE\",\"fullName\":\"a/b\",\"cloneUrl\":\"https://x.fr/a.git\"}").statusCode());
        assertEquals(400, send("GET", "/api/reviews?size=0", null).statusCode());
        assertEquals(400, send("GET", "/api/reviews?size=101", null).statusCode());
        assertEquals(400, send("GET", "/api/reviews?page=abc", null).statusCode());
        assertEquals(400, send("GET", "/api/reviews/1/findings?severity=ENORME", null).statusCode());
    }

    @Test
    void registeringTwiceIsAConflictAndUnknownIdsAreNotFound() throws Exception {
        var fullName = "e2e/" + UUID.randomUUID();
        var first = send("POST", "/api/repositories", registerJson(fullName));
        createdRepositoryId = Long.parseLong(find(ID, first.body()));

        var second = send("POST", "/api/repositories", registerJson(fullName));
        var missing = send("GET", "/api/repositories/999999", null);

        assertEquals(409, second.statusCode());
        assertEquals(404, missing.statusCode());
        assertTrue(missing.body().contains("\"status\":404"), missing.body());
        assertEquals(404, send("GET", "/api/reviews/999999", null).statusCode());
    }

    @Test
    void flagValidationAndUnknownFinding() throws Exception {
        assertEquals(400, send("PUT", "/api/findings/1/flag", "{\"flaggedBy\":\"\"}").statusCode());
        assertEquals(404, send("PUT", "/api/findings/999999/flag", "{\"flaggedBy\":\"alice\"}").statusCode());
        assertEquals(404, send("DELETE", "/api/findings/999999/flag", null).statusCode());
    }

    @Test
    void enabledNeedsAValue() throws Exception {
        var first = send("POST", "/api/repositories", registerJson("e2e/" + UUID.randomUUID()));
        createdRepositoryId = Long.parseLong(find(ID, first.body()));

        assertEquals(400, send("PATCH", "/api/repositories/" + createdRepositoryId + "/enabled", "{}").statusCode());
        var disabled = send("PATCH", "/api/repositories/" + createdRepositoryId + "/enabled", "{\"enabled\":false}");
        assertEquals(200, disabled.statusCode());
        assertTrue(disabled.body().contains("\"enabled\":false"), disabled.body());
    }

    @Test
    void openApiDescribesTheApi() throws Exception {
        var response = send("GET", "/v3/api-docs", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("/api/repositories"));
        assertTrue(response.body().contains("/api/reviews/{id}/findings"));
        assertTrue(response.body().contains("/api/webhooks/github"));
        assertTrue(response.body().contains("/api/findings/{id}/flag"));
    }
}

