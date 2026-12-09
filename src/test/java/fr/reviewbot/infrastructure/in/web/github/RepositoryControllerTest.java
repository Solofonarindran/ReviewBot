package fr.reviewbot.infrastructure.in.web.github;

import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.infrastructure.in.web.RepositoryController;
import fr.reviewbot.infrastructure.in.web.dto.EnabledRequest;
import fr.reviewbot.infrastructure.in.web.dto.RegisterRepositoryRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class RepositoryControllerTest {

    @Autowired
    private RepositoryController controller;

    private static RegisterRepositoryRequest request(String fullName) {
        return new RegisterRepositoryRequest(ModalEnum.Platform.GITHUB, fullName,
                "https://github.com/" + fullName + ".git", "tok", null);
    }

    @Test
    void registerReturnsTheRepositoryAndTheGeneratedSecretOnce() {
        var response = controller.register(request("acme/shop"));

        assertEquals("acme/shop", response.repository().fullName());
        assertTrue(response.repository().hasApiToken());
        assertEquals(64, response.webhookSecret().length());
    }

    @Test
    void registeringTwiceIsAConflict() {
        controller.register(request("acme/shop"));

        var error = assertThrows(ResponseStatusException.class, () -> controller.register(request("acme/shop")));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void listAndGet() {
        long id = controller.register(request("acme/shop")).repository().id();

        assertTrue(controller.list().stream().anyMatch(r -> r.id() == id));
        assertEquals("acme/shop", controller.get(id).fullName());
    }

    @Test
    void unknownRepositoryIsNotFound() {
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> controller.get(999_999L)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> controller.setEnabled(999_999L, new EnabledRequest(true))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> controller.delete(999_999L)).getStatusCode());
    }

    @Test
    void setEnabledAndDelete() {
        long id = controller.register(request("acme/shop")).repository().id();

        assertFalse(controller.setEnabled(id, new EnabledRequest(false)).enabled());
        assertTrue(controller.setEnabled(id, new EnabledRequest(true)).enabled());

        controller.delete(id);
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> controller.get(id)).getStatusCode());
    }
}
