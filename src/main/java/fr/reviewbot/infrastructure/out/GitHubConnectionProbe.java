package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.ConnectionProbe;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.ModalEnum;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Vérifie l'accès à un dépôt GitHub en lisant sa fiche ({@code GET /repos/{owner}/{repo}}).
 * Les redirections ne sont jamais suivies, pour que le jeton ne parte pas ailleurs.
 */
public final class GitHubConnectionProbe implements ConnectionProbe {

    private static final Pattern FULL_NAME = Pattern.compile("^[\\w.-]+/[\\w.-]+$");

    private final String apiUrl;
    private final HttpClient client;

    /** @param apiUrl racine de l'API, par exemple {@code https://api.github.com} */
    public GitHubConnectionProbe(String apiUrl) {
        this(apiUrl, HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10))
                .build());
    }

    GitHubConnectionProbe(String apiUrl, HttpClient client) {
        String url = Objects.requireNonNull(apiUrl, "apiUrl");
        this.apiUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.client = Objects.requireNonNull(client, "client");
    }

    @Override
    public void probe(RepositoryAccess access) throws IOException, InterruptedException {
        Objects.requireNonNull(access, "access");
        if (access.platform() != ModalEnum.Platform.GITHUB) {
            throw new IOException("Test de connexion non disponible pour " + access.platform());
        }
        if (!FULL_NAME.matcher(access.fullName()).matches()) {
            throw new IOException("Nom de dépôt invalide : " + access.fullName());
        }
        var builder = HttpRequest.newBuilder(URI.create(apiUrl + "/repos/" + access.fullName()))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "ReviewBot")
                .GET();
        if (!access.token().isEmpty()) {
            builder.header("Authorization", "Bearer " + access.token());
        }
        HttpResponse<Void> response;
        try {
            response = client.send(builder.build(), HttpResponse.BodyHandlers.discarding());
        } catch (ConnectException | HttpTimeoutException e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new IOException("GitHub injoignable : " + detail, e);
        }
        switch (response.statusCode()) {
            case 200 -> { }
            case 401 -> throw new IOException("GitHub refuse le jeton (401)");
            case 403 -> throw new IOException("Accès refusé par GitHub (403) : jeton sans droit ou limite d'appels atteinte");
            case 404 -> throw new IOException("Dépôt introuvable ou jeton sans accès à " + access.fullName() + " (404)");
            default -> throw new IOException("Réponse inattendue de GitHub : " + response.statusCode());
        }
    }
}

