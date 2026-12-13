package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.CommentPublisher;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.ModalEnum;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Publie un commentaire sur une pull request GitHub (API « issue comments » : une PR est aussi une issue).
 *
 * <p>Les redirections ne sont jamais suivies, pour que le jeton ne parte pas ailleurs.
 */
public final class GitHubCommentPublisher implements CommentPublisher {

    private static final Pattern FULL_NAME = Pattern.compile("^[\\w.-]+/[\\w.-]+$");
    private static final Pattern PR_NUMBER = Pattern.compile("^[1-9]\\d{0,9}$");
    private static final Pattern COMMENT_ID = Pattern.compile("\"id\"\\s*:\\s*(\\d+)");

    private final String apiUrl;
    private final HttpClient client;

    /** @param apiUrl racine de l'API, par exemple {@code https://api.github.com} */
    public GitHubCommentPublisher(String apiUrl) {
        this(apiUrl, HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10))
                .build());
    }

    GitHubCommentPublisher(String apiUrl, HttpClient client) {
        String url = Objects.requireNonNull(apiUrl, "apiUrl");
        this.apiUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.client = Objects.requireNonNull(client, "client");
    }

    /**
     * @throws IllegalArgumentException si le dépôt n'est pas un dépôt GitHub valide ou si le numéro de PR est invalide
     * @throws IOException              si GitHub est injoignable, refuse l'accès ou répond d'une façon inattendue
     */
    @Override
    public String post(RepositoryAccess access, String prNumber, String body)
            throws IOException, InterruptedException {
        Objects.requireNonNull(access, "access");
        Objects.requireNonNull(body, "body");
        if (access.platform() != ModalEnum.Platform.GITHUB || !FULL_NAME.matcher(access.fullName()).matches()) {
            throw new IllegalArgumentException("Dépôt GitHub invalide : " + access.fullName());
        }
        if (prNumber == null || !PR_NUMBER.matcher(prNumber).matches()) {
            throw new IllegalArgumentException("Numéro de PR invalide : " + prNumber);
        }
        var request = HttpRequest.newBuilder(
                        URI.create(apiUrl + "/repos/" + access.fullName() + "/issues/" + prNumber + "/comments"))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/vnd.github+json")
                .header("Content-Type", "application/json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "ReviewBot")
                .header("Authorization", "Bearer " + access.token())
                .POST(HttpRequest.BodyPublishers.ofString("{\"body\":" + quote(body) + "}", StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (ConnectException | HttpTimeoutException e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new IOException("GitHub injoignable : " + detail, e);
        }
        return switch (response.statusCode()) {
            case 201 -> idOf(response.body());
            case 401 -> throw new IOException("GitHub refuse le jeton du dépôt " + access.fullName() + " (401)");
            case 403, 404 -> throw new IOException("Commentaire refusé par GitHub pour " + access.fullName() + "#"
                    + prNumber + " (" + response.statusCode() + ") : le jeton doit pouvoir écrire sur les PR");
            default -> throw new IOException("Réponse inattendue de GitHub : " + response.statusCode());
        };
    }

    private static String idOf(String json) throws IOException {
        var matcher = COMMENT_ID.matcher(json);
        if (!matcher.find()) {
            throw new IOException("Réponse de GitHub sans identifiant de commentaire");
        }
        return matcher.group(1);
    }

    /** Une chaîne JSON : guillemets, antislash et caractères de contrôle échappés. */
    static String quote(String text) {
        var out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
