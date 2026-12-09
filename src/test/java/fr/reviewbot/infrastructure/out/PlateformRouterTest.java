package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.PullRequestSource;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.domain.model.ModalEnum;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlatformRouterTest {

    private static PullRequestSource answering(String text) {
        return new PullRequestSource() {
            @Override
            public String diff(RepositoryAccess access, String prNumber) {
                return text + prNumber;
            }

            @Override
            public Optional<String> file(RepositoryAccess access, String path, String ref) {
                return Optional.of(text + path);
            }
        };
    }

    @Test
    void callsGoToTheSourceOfThePlatform() throws IOException, InterruptedException {
        var router = new PlatformRouter(Map.of(ModalEnum.Platform.GITHUB, answering("gh:")));
        var access = new RepositoryAccess(ModalEnum.Platform.GITHUB, "a/b", "t");

        assertEquals("gh:7", router.diff(access, "7"));
        assertEquals(Optional.of("gh:x"), router.file(access, "x", "main"));
    }

    @Test
    void anUnsupportedPlatformIsAClearError() {
        var router = new PlatformRouter(Map.of(ModalEnum.Platform.GITHUB, answering("gh:")));
        var access = new RepositoryAccess(ModalEnum.Platform.GITLAB, "a/b", "");

        var error = assertThrows(IllegalStateException.class, () -> router.diff(access, "1"));
        assertEquals("Plateforme non prise en charge : GITLAB", error.getMessage());
        assertThrows(IllegalStateException.class, () -> router.file(access, "x", "main"));
    }

    @Test
    void accessNeverPrintsItsToken() {
        var access = new RepositoryAccess(ModalEnum.Platform.GITHUB, "a/b", "ghp_secret");

        assertEquals("RepositoryAccess[platform=GITHUB, fullName=a/b, token=***]", access.toString());
    }

    @Test
    void accessRequiresAFullName() {
        assertThrows(IllegalArgumentException.class, () -> new RepositoryAccess(ModalEnum.Platform.GITHUB, " ", ""));
        assertEquals("", new RepositoryAccess(ModalEnum.Platform.GITHUB, "a/b", null).token());
    }
}

