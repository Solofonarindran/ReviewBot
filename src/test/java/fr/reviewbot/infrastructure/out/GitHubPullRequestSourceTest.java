package fr.reviewbot.infrastructure.out;

import com.sun.net.httpserver.HttpServer;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.ModalEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Vrai serveur HTTP local (JDK) : on vérifie ce qui part vers GitHub et la lecture des réponses. */
class GitHubPullRequestSourceTest {

    private HttpServer server;
    private GitHubPullRequestSource source;
    private final AtomicReference<String> lastPath = new AtomicReference<>("");
    private final AtomicReference<String> lastAccept = new AtomicReference<>("");
    private final AtomicReference<String> lastAuth = new AtomicReference<>("");
    private volatile int status = 200;
    private volatile String body = "";
    private volatile String location = "";

    private final RepositoryAccess access = new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop", "tok");

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            lastPath.set(exchange.getRequestURI().toString());
            lastAccept.set(String.valueOf(exchange.getRequestHeaders().getFirst("Accept")));
            lastAuth.set(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            if (!location.isEmpty()) {
                exchange.getResponseHeaders().add("Location", location);
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
        source = new GitHubPullRequestSource("http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void readsTheDiff() throws IOException, InterruptedException {
        body = "diff --git a/A b/A\n";

        assertEquals("diff --git a/A b/A\n", source.diff(access, "42"));
        assertEquals("/repos/acme/shop/pulls/42", lastPath.get());
        assertEquals("application/vnd.github.v3.diff", lastAccept.get());
        assertEquals("Bearer tok", lastAuth.get());
    }

    @Test
    void noTokenMeansNoAuthorizationHeader() throws IOException, InterruptedException {
        body = "x";

        source.diff(new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop", ""), "1");

        assertEquals("null", lastAuth.get());
    }

    @Test
    void readsAFileAtAVersion() throws IOException, InterruptedException {
        body = "tools:\n  pmd: false\n";

        Optional<String> content = source.file(access, ".reviewbot.yml", "abc123");

        assertEquals(Optional.of("tools:\n  pmd: false\n"), content);
        assertEquals("/repos/acme/shop/contents/.reviewbot.yml?ref=abc123", lastPath.get());
        assertEquals("application/vnd.github.raw+json", lastAccept.get());
    }

    @Test
    void aMissingFileIsEmpty() throws IOException, InterruptedException {
        status = 404;

        assertTrue(source.file(access, ".reviewbot.yml", "abc").isEmpty());
    }

    @Test
    void aMissingPullRequestIsAClearError() {
        status = 404;

        var error = assertThrows(IOException.class, () -> source.diff(access, "9"));
        assertTrue(error.getMessage().contains("acme/shop#9"));
    }

    @Test
    void refusedTokenIsExplained() {
        status = 401;
        var unauthorized = assertThrows(IOException.class, () -> source.diff(access, "1"));
        assertTrue(unauthorized.getMessage().contains("401"));

        status = 403;
        var forbidden = assertThrows(IOException.class, () -> source.diff(access, "1"));
        assertTrue(forbidden.getMessage().contains("403"));
    }

    @Test
    void theErrorNeverContainsTheToken() {
        status = 401;

        var error = assertThrows(IOException.class, () -> source.diff(access, "1"));

        assertTrue(!error.getMessage().contains("tok"));
    }

    @Test
    void otherStatusesAreErrors() {
        status = 500;

        var error = assertThrows(IOException.class, () -> source.diff(access, "1"));
        assertTrue(error.getMessage().contains("500"));
        assertThrows(IOException.class, () -> source.file(access, "a.yml", "main"));
    }

    @Test
    void redirectsAreNeverFollowed() {
        status = 302;
        location = "http://127.0.0.1:1/elsewhere";

        var error = assertThrows(IOException.class, () -> source.diff(access, "1"));
        assertTrue(error.getMessage().contains("302"));
    }

    @Test
    void tooLargeResponsesAreRefused() {
        body = "x".repeat(GitHubPullRequestSource.MAX_BYTES + 1);

        var error = assertThrows(IOException.class, () -> source.diff(access, "1"));
        assertTrue(error.getMessage().contains("trop grande"));
    }

    @Test
    void unreachableServerIsAClearError() {
        server.stop(0);

        var error = assertThrows(IOException.class, () -> source.diff(access, "1"));
        assertTrue(error.getMessage().startsWith("GitHub injoignable"));
    }

    @Test
    void badInputsAreRejectedBeforeAnyCall() {
        assertThrows(IllegalArgumentException.class, () -> source.diff(access, "../x"));
        assertThrows(IllegalArgumentException.class, () -> source.diff(access, null));
        assertThrows(IllegalArgumentException.class, () -> source.diff(access, "0"));
        assertThrows(IllegalArgumentException.class,
                () -> source.diff(new RepositoryAccess(ModalEnum.Platform.GITHUB, "a b/c", ""), "1"));
        assertThrows(IllegalArgumentException.class, () -> source.file(access, "../etc/passwd", "main"));
        assertThrows(IllegalArgumentException.class, () -> source.file(access, null, "main"));
        assertThrows(IllegalArgumentException.class, () -> source.file(access, "a.yml", "x y"));
        assertThrows(IllegalArgumentException.class, () -> source.file(access, "a.yml", null));
        assertEquals("", lastPath.get());
    }
}

