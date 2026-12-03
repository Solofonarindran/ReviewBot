package fr.reviewbot.infrastructure.in.web;

import fr.reviewbot.application.port.in.ManageRepositories;
import fr.reviewbot.application.port.in.RegisterResult;
import fr.reviewbot.infrastructure.in.web.dto.EnabledRequest;
import fr.reviewbot.infrastructure.in.web.dto.RegisterRepositoryRequest;
import fr.reviewbot.infrastructure.in.web.dto.RegisteredRepositoryResponse;
import fr.reviewbot.infrastructure.in.web.dto.RepositoryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/repositories")
@Tag(name = "Dépôts", description = "Dépôts Git surveillés par ReviewBot")
public final class RepositoryController {

    private final ManageRepositories repositories;

    public RepositoryController(ManageRepositories repositories) {
        this.repositories = Objects.requireNonNull(repositories, "repositories");
    }

    @GetMapping
    @Operation(summary = "Lister les dépôts")
    public List<RepositoryResponse> list() {
        return repositories.list().stream().map(RepositoryResponse::from).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Voir un dépôt")
    public RepositoryResponse get(@PathVariable long id) {
        return repositories.find(id).map(RepositoryResponse::from).orElseThrow(() -> notFound(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Enregistrer un dépôt",
            description = "Si aucun secret de webhook n'est fourni, ReviewBot en génère un et le renvoie "
                    + "une seule fois dans la réponse. Les jetons et secrets sont stockés chiffrés.")
    public RegisteredRepositoryResponse register(@Valid @RequestBody RegisterRepositoryRequest request) {
        return switch (repositories.register(request.toCommand())) {
            case RegisterResult.Created created -> RegisteredRepositoryResponse.from(created);
            case RegisterResult.AlreadyRegistered already -> throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Ce dépôt est déjà enregistré (id " + already.existing().id() + ")");
        };
    }

    @PatchMapping("/{id}/enabled")
    @Operation(summary = "Activer ou désactiver un dépôt",
            description = "Un dépôt désactivé ne déclenche plus de revue.")
    public RepositoryResponse setEnabled(@PathVariable long id, @Valid @RequestBody EnabledRequest request) {
        return repositories.setEnabled(id, request.enabled())
                .map(RepositoryResponse::from)
                .orElseThrow(() -> notFound(id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer un dépôt", description = "Supprime aussi ses revues et leurs résultats.")
    public void delete(@PathVariable long id) {
        if (!repositories.delete(id)) {
            throw notFound(id);
        }
    }

    private static ResponseStatusException notFound(long id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Dépôt introuvable : " + id);
    }
}

