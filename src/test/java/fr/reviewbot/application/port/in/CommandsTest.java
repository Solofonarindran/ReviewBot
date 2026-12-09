package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Unset;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommandsTest {

    @Test
    void registerCommandReplacesNullsByUnsetValues() {
        var command = new RegisterCommand(ModalEnum.Platform.GITHUB, "acme/shop", "https://github.com/acme/shop.git", null, null);

        assertEquals(Unset.TEXT, command.apiToken());
        assertEquals(Unset.TEXT, command.webhookSecret());
    }

    @Test
    void registerCommandChecksRequiredFields() {
        assertThrows(NullPointerException.class,
                () -> new RegisterCommand(null, "acme/shop", "https://x", "", ""));
        assertThrows(IllegalArgumentException.class,
                () -> new RegisterCommand(ModalEnum.Platform.GITHUB, " ", "https://x", "", ""));
        assertThrows(IllegalArgumentException.class,
                () -> new RegisterCommand(ModalEnum.Platform.GITHUB, "acme/shop", null, "", ""));
    }

    @Test
    void pullRequestEventReplacesNullsByUnsetValues() {
        var event = new PullRequestEvent(ModalEnum.Platform.GITHUB, "acme/shop", "7", null, null, null, null, "sha");

        assertEquals(Unset.TEXT, event.title());
        assertEquals(Unset.TEXT, event.author());
        assertEquals(Unset.TEXT, event.sourceBranch());
        assertEquals(Unset.TEXT, event.targetBranch());
    }

    @Test
    void pullRequestEventChecksRequiredFields() {
        assertThrows(NullPointerException.class,
                () -> new PullRequestEvent(null, "acme/shop", "7", "", "", "", "", "sha"));
        assertThrows(IllegalArgumentException.class,
                () -> new PullRequestEvent(ModalEnum.Platform.GITHUB, "", "7", "", "", "", "", "sha"));
        assertThrows(IllegalArgumentException.class,
                () -> new PullRequestEvent(ModalEnum.Platform.GITHUB, "acme/shop", null, "", "", "", "", "sha"));
        assertThrows(IllegalArgumentException.class,
                () -> new PullRequestEvent(ModalEnum.Platform.GITHUB, "acme/shop", "7", "", "", "", "", " "));
    }
}
