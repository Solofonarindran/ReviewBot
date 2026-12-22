package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.ModalEnum;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitRepositoryClonerTest {

    private static final RepositoryAccess ACCESS = new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop", "SECRET");

    @TempDir
    Path directory;

    private Path origin;
    private String firstCommit;
    private GitRepositoryCloner cloner;

    private static void sh(Path dir, String script) throws Exception {
        var result = ProcessRunner.run(List.of("sh", "-c", script), dir,
                Map.of("PATH", "/usr/local/bin:/usr/bin:/bin", "HOME", dir.toString()), Duration.ofSeconds(30), 10_000);
        assertThat(result.exitCode()).as(result.output()).isZero();
    }

    @BeforeEach
    void repository() throws Exception {
        var probe = ProcessRunner.run(List.of("git", "--version"), directory,
                Map.of("PATH", "/usr/local/bin:/usr/bin:/bin"), Duration.ofSeconds(10), 1000);
        Assumptions.assumeTrue(probe.exitCode() == 0, "git absent");
        origin = Files.createDirectories(directory.resolve("origin"));
        sh(origin, "git init -q && git config user.email a@b.c && git config user.name nom"
                + " && echo 'class A {}' > A.java && ln -s /etc/passwd lien && git add . && git commit -q -m un"
                + " && git rev-parse HEAD > ../sha.txt"
                + " && echo 'class B {}' > B.java && git add B.java && git commit -q -m deux");
        firstCommit = Files.readString(directory.resolve("sha.txt")).strip();
        cloner = new GitRepositoryCloner(new GitRepositoryCloner.Settings("git", Duration.ofSeconds(60), Set.of("file")));
    }

    private String url() {
        return "file://" + origin;
    }

    @Test
    void checksOutTheRequestedVersionOnly() throws Exception {
        try (var checkout = cloner.checkout(ACCESS, url(), firstCommit)) {
            assertThat(checkout.root().resolve("A.java")).exists();
            assertThat(checkout.root().resolve("B.java")).doesNotExist();
        }
    }

    @Test
    void closingDeletesEverythingWithoutFollowingLinks() throws Exception {
        Path root;
        try (var checkout = cloner.checkout(ACCESS, url(), firstCommit)) {
            root = checkout.root();
            assertThat(Files.isSymbolicLink(root.resolve("lien"))).isTrue();
        }

        assertThat(root).doesNotExist();
        assertThat(Path.of("/etc/passwd")).exists();
    }

    @Test
    void aBadVersionIsRefusedBeforeAnyWork() {
        assertThatThrownBy(() -> cloner.checkout(ACCESS, url(), "pas-un-sha")).isInstanceOf(IOException.class)
                .hasMessageContaining("Version invalide");
        assertThatThrownBy(() -> cloner.checkout(ACCESS, url(), "--upload-pack=x")).isInstanceOf(IOException.class);
    }

    @Test
    void onlyAllowedProtocolsAreAccepted() {
        assertThatThrownBy(() -> cloner.checkout(ACCESS, "https://github.com/acme/shop.git", firstCommit))
                .isInstanceOf(IOException.class).hasMessageContaining("Protocole refusé");
        assertThatThrownBy(() -> cloner.checkout(ACCESS, "ext::sh -c id", firstCommit))
                .isInstanceOf(IOException.class);
    }

    @Test
    void credentialsInTheUrlAreRefused() {
        var https = new GitRepositoryCloner(GitRepositoryCloner.Settings.defaults());

        assertThatThrownBy(() -> https.checkout(ACCESS, "https://nom:mdp@github.com/acme/shop.git", firstCommit))
                .isInstanceOf(IOException.class).hasMessageContaining("identifiants");
    }

    @Test
    void aFailureNamesGitsReasonWithoutTheTokenAndLeavesNothingBehind() throws Exception {
        long before = leftovers();

        assertThatThrownBy(() -> cloner.checkout(ACCESS, url(), "0123456789abcdef"))
                .isInstanceOf(IOException.class).hasMessageContaining("git fetch a échoué")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("SECRET"));
        assertThat(leftovers()).isEqualTo(before);
    }

    private static long leftovers() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(p -> p.getFileName().toString().startsWith("reviewbot-checkout-")).count();
        }
    }

    @Test
    void theTokenTravelsInAnHttpHeaderOfTheEnvironmentOnly() {
        var https = new GitRepositoryCloner(GitRepositoryCloner.Settings.defaults());

        Map<String, String> env = https.environment(directory, ACCESS, URI.create("https://github.com/acme/shop.git"));

        assertThat(env.get("GIT_CONFIG_COUNT")).isEqualTo("2");
        assertThat(env.get("GIT_CONFIG_KEY_0")).isEqualTo("http.followRedirects");
        assertThat(env.get("GIT_CONFIG_KEY_1")).isEqualTo("http.extraHeader");
        assertThat(env.get("GIT_CONFIG_VALUE_1")).startsWith("Authorization: Basic ");
        assertThat(env.values()).doesNotContain("SECRET");
        assertThat(env.get("GIT_ALLOW_PROTOCOL")).isEqualTo("https");
        assertThat(env.get("GIT_TERMINAL_PROMPT")).isEqualTo("0");
        assertThat(env.get("HOME")).isEqualTo(directory.toString());
    }

    @Test
    void noTokenMeansNoAuthorizationHeader() {
        var https = new GitRepositoryCloner(GitRepositoryCloner.Settings.defaults());
        var anonymous = new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop", "");

        Map<String, String> env = https.environment(directory, anonymous, URI.create("https://github.com/acme/shop.git"));

        assertThat(env.get("GIT_CONFIG_COUNT")).isEqualTo("1");
        assertThat(env).doesNotContainKey("GIT_CONFIG_KEY_1");
    }

    @Test
    void settingsRefuseNonsense() {
        assertThatThrownBy(() -> new GitRepositoryCloner.Settings("git", Duration.ZERO, Set.of("https")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GitRepositoryCloner.Settings("git", Duration.ofSeconds(1), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

