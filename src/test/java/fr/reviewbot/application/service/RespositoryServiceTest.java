package fr.reviewbot.application.service;

import fr.reviewbot.application.port.in.ManageRepositories;
import fr.reviewbot.application.port.in.RegisterCommand;
import fr.reviewbot.application.port.in.RegisterResult;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.SecretCipher;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Repository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class RepositoryServiceTest {

    @Autowired
    private ManageRepositories manage;

    @Autowired
    private RepositoryStore store;

    @Autowired
    private SecretCipher cipher;

    private static RegisterCommand command(String fullName, String token, String secret) {
        return new RegisterCommand(ModalEnum.Platform.GITHUB, fullName, "https://github.com/" + fullName + ".git", token, secret);
    }

    private RegisterResult.Created created(RegisterCommand command) {
        return (RegisterResult.Created) manage.register(command);
    }

    @Test
    void registerGeneratesASecretWhenNoneIsGiven() {
        var result = created(command("acme/shop", "", ""));

        assertEquals(64, result.generatedWebhookSecret().length());
        var stored = store.findById(result.repository().id()).orElseThrow();
        assertEquals(result.generatedWebhookSecret(), cipher.decrypt(stored.webhookSecretEncrypted()));
    }

    @Test
    void registerKeepsTheGivenSecretAndDoesNotReturnIt() {
        var result = created(command("acme/shop", "", "mon-secret"));

        assertEquals("", result.generatedWebhookSecret());
        var stored = store.findById(result.repository().id()).orElseThrow();
        assertEquals("mon-secret", cipher.decrypt(stored.webhookSecretEncrypted()));
    }

    @Test
    void tokenAndSecretAreStoredEncrypted() {
        var result = created(command("acme/shop", "ghp_secretToken", "mon-secret"));

        var stored = store.findById(result.repository().id()).orElseThrow();
        assertNotEquals("ghp_secretToken", stored.apiTokenEncrypted());
        assertNotEquals("mon-secret", stored.webhookSecretEncrypted());
        assertEquals("ghp_secretToken", cipher.decrypt(stored.apiTokenEncrypted()));
    }

    @Test
    void missingTokenStaysEmpty() {
        var result = created(command("acme/shop", "", ""));

        assertEquals("", result.repository().apiTokenEncrypted());
    }

    @Test
    void registeringTwiceIsRefused() {
        var first = created(command("acme/shop", "", ""));

        var second = manage.register(command("acme/shop", "", ""));

        var already = (RegisterResult.AlreadyRegistered) second;
        assertEquals(first.repository().id(), already.existing().id());
    }

    @Test
    void sameNameOnAnotherPlatformIsAllowed() {
        created(command("acme/shop", "", ""));

        var other = manage.register(new RegisterCommand(ModalEnum.Platform.GITLAB, "acme/shop",
                "https://gitlab.com/acme/shop.git", "", ""));

        assertInstanceOf(RegisterResult.Created.class, other);
    }

    @Test
    void listAndFind() {
        var saved = created(command("acme/shop", "", "")).repository();

        assertTrue(manage.list().stream().anyMatch(r -> r.id() == saved.id()));
        assertEquals("acme/shop", manage.find(saved.id()).orElseThrow().fullName());
        assertTrue(manage.find(999_999L).isEmpty());
    }

    @Test
    void setEnabledChangesOnlyThatFlag() {
        var saved = created(command("acme/shop", "tok", "")).repository();

        Repository disabled = manage.setEnabled(saved.id(), false).orElseThrow();
        Repository enabled = manage.setEnabled(saved.id(), true).orElseThrow();

        assertFalse(disabled.enabled());
        assertTrue(enabled.enabled());
        assertEquals(saved.apiTokenEncrypted(), disabled.apiTokenEncrypted());
        assertEquals(saved.webhookSecretEncrypted(), disabled.webhookSecretEncrypted());
        assertTrue(manage.setEnabled(999_999L, true).isEmpty());
    }

    @Test
    void deleteRemovesTheRepositoryOnce() {
        var saved = created(command("acme/shop", "", "")).repository();

        assertTrue(manage.delete(saved.id()));
        assertFalse(manage.delete(saved.id()));
        assertTrue(manage.find(saved.id()).isEmpty());
    }
}

