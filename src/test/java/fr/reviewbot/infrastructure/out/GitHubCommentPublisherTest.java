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
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Vrai serveur HTTP local (JDK) : on vérifie ce qui part vers GitHub et la lecture de la réponse. */
class GitHubCommentPublisherTest {

    private HttpServer server;
    private GitHubCommentPublisher publisher;
    private final AtomicReference<String> method = new AtomicReference<>("");
    private final AtomicReference<String> path = new AtomicReference<>("");
    private final AtomicReference<String> auth = new AtomicReference<>("");
    private final AtomicReference<String> sent = new AtomicReference<>("");
    private volatile int status = 201;
    private volatile String reply = "{\"url\":\"u\",\"id\":987,\"user\":{\"id\":5}}";

    private final RepositoryAccess access = new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop", "tok");

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().toString());
            auth.set(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
        publisher = new GitHubCommentPublisher("http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void postsTheCommentAndReturnsItsId() throws IOException, InterruptedException {
        assertEquals("987", publisher.post(access, "42", "Bonjour \"toi\"\nligne 2"));

        assertEquals("POST", method.get());
        assertEquals("/repos/acme/shop/issues/42/comments", path.get());
        assertEquals("Bearer tok", auth.get());
        assertEquals("{\"body\":\"Bonjour \\\"toi\\\"\\nligne 2\"}", sent.get());
    }

    @Test
    void refusedAccessIsAnIoException() {
        status = 403;
        reply = "";

        var error = assertThrows(IOException.class, () -> publisher.post(access, "42", "x"));

        assertTrue(error.getMessage().contains("403"));
    }

    @Test
    void anInvalidTokenIsAnIoException() {
        status = 401;
        reply = "";

        assertTrue(assertThrows(IOException.class, () -> publisher.post(access, "42", "x"))
                .getMessage().contains("401"));
    }

    @Test
    void anUnexpectedStatusIsAnIoException() {
        status = 500;
        reply = "";

        assertTrue(assertThrows(IOException.class, () -> publisher.post(access, "42", "x"))
                .getMessage().contains("500"));
    }

    @Test
    void aReplyWithoutIdIsAnIoException() {
        reply = "{}";

        assertThrows(IOException.class, () -> publisher.post(access, "42", "x"));
    }

    @Test
    void anUnreachableServerIsAnIoException() {
        server.stop(0);

        assertThrows(IOException.class, () -> publisher.post(access, "42", "x"));
    }

    @Test
    void invalidArgumentsAreRejectedBeforeAnyCall() {
        assertThrows(IllegalArgumentException.class, () -> publisher.post(access, "../x", "x"));
        assertThrows(IllegalArgumentException.class, () -> publisher.post(access, null, "x"));
        assertThrows(IllegalArgumentException.class,
                () -> publisher.post(new RepositoryAccess(ModalEnum.Platform.GITHUB, "pas un nom", "t"), "1", "x"));
        assertThrows(IllegalArgumentException.class,
                () -> publisher.post(new RepositoryAccess(ModalEnum.Platform.GITLAB, "acme/shop", "t"), "1", "x"));
        assertEquals("", method.get());
    }

    @Test
    void quoteEscapesControlCharacters() {
        assertEquals("\"a\\\\b\\t\\u0001\"", GitHubCommentPublisher.quote("a\\b\t\u0001"));
    }
}
