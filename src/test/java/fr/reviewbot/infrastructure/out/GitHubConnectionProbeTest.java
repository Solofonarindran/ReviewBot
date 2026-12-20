package fr.reviewbot.infrastructure.out;

import com.sun.net.httpserver.HttpServer;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.ModalEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitHubConnectionProbeTest {

    private HttpServer server;
    private GitHubConnectionProbe probe;
    private volatile int status;
    private final List<String> paths = new CopyOnWriteArrayList<>();
    private final List<String> authorizations = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws IOException {
        status = 200;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            paths.add(exchange.getRequestURI().getPath());
            authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        probe = new GitHubConnectionProbe("http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static RepositoryAccess access(String token) {
        return new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop", token);
    }

    @Test
    void readsTheRepositoryWithTheToken() throws Exception {
        probe.probe(access("ghp_abc"));

        assertThat(paths).containsExactly("/repos/acme/shop");
        assertThat(authorizations).containsExactly("Bearer ghp_abc");
    }

    @Test
    void worksWithoutTokenForPublicRepositories() throws Exception {
        probe.probe(access(""));

        assertThat(authorizations).containsExactly("null");
    }

    @Test
    void explainsEachRefusal() {
        List<String> messages = new ArrayList<>();
        for (int code : new int[] {401, 403, 404, 500}) {
            status = code;
            assertThatThrownBy(() -> probe.probe(access("t"))).isInstanceOf(IOException.class)
                    .satisfies(e -> messages.add(e.getMessage()));
        }
        assertThat(messages.get(0)).contains("401");
        assertThat(messages.get(1)).contains("403");
        assertThat(messages.get(2)).contains("acme/shop").contains("404");
        assertThat(messages.get(3)).contains("500");
    }

    @Test
    void redirectionsAreNotFollowed() {
        status = 302;
        assertThatThrownBy(() -> probe.probe(access("t"))).isInstanceOf(IOException.class)
                .hasMessageContaining("302");
        assertThat(paths).hasSize(1);
    }

    @Test
    void otherPlatformsAreNotSupported() {
        var gitlab = new RepositoryAccess(ModalEnum.Platform.GITLAB, "acme/shop", "t");
        assertThatThrownBy(() -> probe.probe(gitlab)).isInstanceOf(IOException.class).hasMessageContaining("GITLAB");
        assertThat(paths).isEmpty();
    }

    @Test
    void invalidNamesNeverReachTheNetwork() {
        var bad = new RepositoryAccess(ModalEnum.Platform.GITHUB, "acme/shop/../../admin", "t");
        assertThatThrownBy(() -> probe.probe(bad)).isInstanceOf(IOException.class).hasMessageContaining("invalide");
        assertThat(paths).isEmpty();
    }

    @Test
    void unreachableServerIsAnIoProblem() {
        server.stop(0);
        assertThatThrownBy(() -> probe.probe(access("t"))).isInstanceOf(IOException.class);
    }
}
