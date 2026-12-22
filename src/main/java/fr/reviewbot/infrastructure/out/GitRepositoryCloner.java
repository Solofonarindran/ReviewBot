package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.Checkout;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.application.port.out.RepositoryCloner;
import fr.reviewbot.domain.model.ModalEnum;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Récupère une version précise d'un dépôt avec git ({@code init}, {@code fetch --depth 1 <sha>}, {@code checkout}).
 * Le jeton passe par une variable d'environnement de git (jamais dans les arguments, que d'autres processus
 * peuvent lire), les redirections ne sont pas suivies et aucune configuration de l'utilisateur n'est lue.
 * Seuls les protocoles autorisés par les réglages sont acceptés ({@code https} par défaut).
 */
public final class GitRepositoryCloner implements RepositoryCloner {

    private static final Pattern SHA = Pattern.compile("^[0-9a-fA-F]{7,64}$");
    private static final int MAX_OUTPUT = 16 * 1024;

    /**
     * Réglages du clonage.
     *
     * @param git     programme git (nom ou chemin)
     * @param timeout durée maximale de chaque commande git
     * @param schemes protocoles acceptés pour l'adresse du dépôt, par exemple {@code https}
     */
    public record Settings(String git, Duration timeout, Set<String> schemes) {

        public Settings {
            Objects.requireNonNull(git, "git");
            Objects.requireNonNull(timeout, "timeout");
            schemes = Set.copyOf(schemes);
            if (git.isBlank() || timeout.isZero() || timeout.isNegative() || schemes.isEmpty()) {
                throw new IllegalArgumentException("Réglages de clonage invalides");
            }
        }

        /** git, 2 minutes par commande, https seulement. */
        public static Settings defaults() {
            return new Settings("git", Duration.ofMinutes(2), Set.of("https"));
        }
    }

    private final Settings settings;

    public GitRepositoryCloner(Settings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public Checkout checkout(RepositoryAccess access, String cloneUrl, String commitSha)
            throws IOException, InterruptedException {
        Objects.requireNonNull(access, "access");
        checkSha(commitSha);
        URI uri = checkUrl(cloneUrl);
        Path directory = Files.createTempDirectory("reviewbot-checkout-");
        boolean done = false;
        try {
            Map<String, String> environment = environment(directory, access, uri);
            git(directory, environment, access, "init", "--quiet");
            git(directory, environment, access, "remote", "add", "origin", cloneUrl);
            git(directory, environment, access, "fetch", "--quiet", "--depth", "1", "--no-tags", "origin", commitSha);
            git(directory, environment, access, "-c", "advice.detachedHead=false", "checkout", "--quiet", "--detach",
                    "FETCH_HEAD");
            done = true;
            return new Checkout(directory);
        } finally {
            if (!done) {
                Checkout.deleteQuietly(directory);
            }
        }
    }

    private static void checkSha(String commitSha) throws IOException {
        if (commitSha == null || !SHA.matcher(commitSha).matches()) {
            throw new IOException("Version invalide : " + commitSha);
        }
    }

    private URI checkUrl(String cloneUrl) throws IOException {
        URI uri;
        try {
            uri = new URI(Objects.requireNonNull(cloneUrl, "cloneUrl"));
        } catch (URISyntaxException e) {
            throw new IOException("Adresse de dépôt invalide : " + cloneUrl, e);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!settings.schemes().contains(scheme)) {
            throw new IOException("Protocole refusé pour le clonage : '" + scheme + "' (autorisés : "
                    + settings.schemes() + ")");
        }
        if (uri.getUserInfo() != null) {
            throw new IOException("L'adresse du dépôt ne doit pas contenir d'identifiants");
        }
        return uri;
    }

    /** Variables d'environnement de git : aucune configuration utilisateur, pas de saisie, jeton en en-tête. */
    Map<String, String> environment(Path home, RepositoryAccess access, URI uri) {
        Map<String, String> env = new HashMap<>();
        env.put("PATH", "/usr/local/bin:/usr/bin:/bin");
        env.put("HOME", home.toString());
        env.put("LC_ALL", "C");
        env.put("GIT_CONFIG_NOSYSTEM", "1");
        env.put("GIT_TERMINAL_PROMPT", "0");
        env.put("GIT_LFS_SKIP_SMUDGE", "1");
        env.put("GIT_ALLOW_PROTOCOL", String.join(":", settings.schemes()));
        List<String[]> config = new ArrayList<>();
        config.add(new String[] {"http.followRedirects", "false"});
        if (!access.token().isEmpty() && "https".equalsIgnoreCase(uri.getScheme())) {
            String credentials = userFor(access.platform()) + ":" + access.token();
            String basic = Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
            config.add(new String[] {"http.extraHeader", "Authorization: Basic " + basic});
        }
        env.put("GIT_CONFIG_COUNT", Integer.toString(config.size()));
        for (int i = 0; i < config.size(); i++) {
            env.put("GIT_CONFIG_KEY_" + i, config.get(i)[0]);
            env.put("GIT_CONFIG_VALUE_" + i, config.get(i)[1]);
        }
        return env;
    }

    private static String userFor(ModalEnum.Platform platform) {
        return switch (platform) {
            case GITHUB -> "x-access-token";
            case GITLAB -> "oauth2";
            case BITBUCKET -> "x-token-auth";
        };
    }

    private void git(Path directory, Map<String, String> environment, RepositoryAccess access, String... arguments)
            throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add(settings.git());
        command.addAll(List.of(arguments));
        var result = ProcessRunner.run(command, directory, environment, settings.timeout(), MAX_OUTPUT);
        if (result.timedOut()) {
            throw new IOException("git " + subcommand(arguments) + " dépasse "
                    + settings.timeout().toSeconds() + " s");
        }
        if (result.exitCode() != 0) {
            throw new IOException("git " + subcommand(arguments) + " a échoué (code " + result.exitCode() + ") : "
                    + scrub(result.output(), access.token()));
        }
    }

    private static String subcommand(String[] arguments) {
        return arguments[0].equals("-c") ? arguments[2] : arguments[0];
    }

    /** La sortie de git sans le jeton, au cas où il y apparaîtrait. */
    private static String scrub(String output, String token) {
        String text = output.strip();
        if (!token.isEmpty()) {
            text = text.replace(token, "***");
        }
        return text.length() > 500 ? text.substring(0, 500) + "..." : text;
    }
}
