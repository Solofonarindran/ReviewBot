package fr.reviewbot.infrastructure.in.web;

import fr.reviewbot.application.port.in.TestConnection;
import fr.reviewbot.infrastructure.in.web.dto.ConnectionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Objects;

@RestController
@RequestMapping("/api/repositories")
@Tag(name = "Dépôts", description = "Dépôts Git surveillés par ReviewBot")
public final class RepositoryTestController {

    private final TestConnection connection;

    public RepositoryTestController(TestConnection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    @PostMapping("/{id}/test")
    @Operation(summary = "Tester la connexion à un dépôt",
            description = "Appelle la plateforme avec le jeton enregistré. Toujours 200 si le dépôt existe : "
                    + "le champ ok dit si la connexion a réussi, message explique pourquoi sinon.")
    public ConnectionResponse test(@PathVariable long id) throws InterruptedException {
        return connection.test(id).map(ConnectionResponse::from).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dépôt introuvable : " + id));
    }
}
