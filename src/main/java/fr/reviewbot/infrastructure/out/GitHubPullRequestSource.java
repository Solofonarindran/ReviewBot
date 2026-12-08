package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.PullRequestSource;
import fr.reviewbot.application.port.out.RepositoryAccess;

import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Lit une pull request par l'API REST de GitHub : le diff, et les fichiers du dépôt à une version donnée.
 *
 * <p>Protections : le nom du dépôt, le numéro de PR et le chemin sont revérifiés avant de fabriquer l'URL,
 * les redirections ne sont jamais suivies (le jeton ne doit pas partir ailleurs) et la taille des réponses
 * est plafonnée.
 *
 * <p>Les erreurs venant de GitHub ou du réseau sont des {@link IOException} ; un argument invalide est une
 * {@link IllegalArgumentException} (erreur de programmation).
 */
public final class GitHubPullRequestSource implements PullRequestSource {

    static final int MAX_BYTES = 5 * 1024 * 1024;

    private static final Pattern FULL_NAME = Pattern.compile("^[\\w.-]+/[\\w.-]+$");
    private static final Pattern PR_NUMBER = Pattern.compile("^[1-9]\\d{0,9}$");
    private static final Pattern SAFE_PATH = Pattern.compile("^[\\w./-]+$");
    private static final Pattern SAFE_REF = Pattern.compile("^[\\w./-]+$");

    private final String apiUrl;
    private final HttpClient client;

    /** @param apiUrl racine de l'API, par exemple {@code https://api.github.com} (sans "/" final) */
    public GitHubPullRequestSource(String apiUrl) {
        this(apiUrl, HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10))
                .build());
    }

    GitHubPullRequestSource(String apiUrl, HttpClient client) {
        String url = Objects.requireNonNull(apiUrl, "apiUrl");
        this.apiUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.client = Objects.requireNonNull(client, "client");
    }

    /**
     * @throws IllegalArgumentException si le nom du dépôt ou le numéro de PR est invalide
     * @throws IOException              si GitHub est injoignable, refuse l'accès, ne trouve pas la PR ou répond
     *                                  d'une façon inattendue
     */
    @Override
    public String diff(RepositoryAccess access, String prNumber) throws IOException, InterruptedException {
        checkRepository(access);
        if (prNumber == null || !PR_NUMBER.matcher(prNumber).matches()) {
            throw new IllegalArgumentException("Numéro de PR invalide : " + prNumber);
        }
        var response = get(access, repoUrl(access) + "/pulls/" + prNumber, "application/vnd.github.v3.diff");
        return switch (response.status()) {
            case 200 -> response.body();
            case 404 -> throw new IOException(
                    "PR introuvable ou dépôt inaccessible : " + access.fullName() + "#" + prNumber);
            default -> throw failure(response.status(), access);
        };
    }

    /**
     * @throws IllegalArgumentException si le nom du dépôt, le chemin ou la référence est invalide
     * @throws IOException              si GitHub est injoignable, refuse l'accès ou répond d'une façon inattendue
     */
    @Override
    public Optional<String> file(RepositoryAccess access, String path, String ref)
            throws IOException, InterruptedException {
        checkRepository(access);
        if (path == null || !SAFE_PATH.matcher(path).matches() || path.contains("..")) {
            throw new IllegalArgumentException("Chemin invalide : " + path);
        }
        if (ref == null || !SAFE_REF.matcher(ref).matches()) {
            throw new IllegalArgumentException("Référence invalide : " + ref);
        }
        String url = repoUrl(access) + "/contents/" + path + "?ref=" + URLEncoder.encode(ref, StandardCharsets.UTF_8);
        var response = get(access, url, "application/vnd.github.raw+json");
        return switch (response.status()) {
            case 200 -> Optional.of(response.body());
            case 404 -> Optional.empty();
            default -> throw failure(response.status(), access);
        };
    }

    private static void checkRepository(RepositoryAccess access) {
        Objects.requireNonNull(access, "access");
        if (!FULL_NAME.matcher(access.fullName()).matches()) {
            throw new IllegalArgumentException("Nom de dépôt invalide : " + access.fullName());
        }
    }

    private String repoUrl(RepositoryAccess access) {
        return apiUrl + "/repos/" + access.fullName();
    }

    private record Response(int status, String body) {
    }

    private Response get(RepositoryAccess access, String url, String accept) throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", accept)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "ReviewBot")
                .GET();
        if (!access.token().isEmpty()) {
            builder.header("Authorization", "Bearer " + access.token());
        }
        try {
            var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = response.body()) {
                return new Response(response.statusCode(), readLimited(in));
            }
        } catch (ConnectException | HttpTimeoutException e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new IOException("GitHub injoignable : " + detail, e);
        }
    }

    private static String readLimited(InputStream in) throws IOException {
        byte[] bytes = in.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new IOException("Réponse de GitHub trop grande (plus de " + MAX_BYTES + " octets)");
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static IOException failure(int status, RepositoryAccess access) {
        return switch (status) {
            case 401 -> new IOException("GitHub refuse le jeton du dépôt " + access.fullName() + " (401)");
            case 403 -> new IOException(
                    "Accès refusé par GitHub pour " + access.fullName() + " (403) : jeton sans droit ou quota atteint");
            default -> new IOException("Réponse inattendue de GitHub : " + status);
        };
    }
}