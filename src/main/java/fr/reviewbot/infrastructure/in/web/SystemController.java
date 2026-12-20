package fr.reviewbot.infrastructure.in.web;

import fr.reviewbot.application.port.in.QuerySystem;
import fr.reviewbot.infrastructure.in.web.dto.SystemStatusResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

@RestController
@RequestMapping("/api/system")
@Tag(name = "Statut", description = "Vérifier que l'application répond")
public final class SystemController {

    private final QuerySystem system;

    public SystemController(QuerySystem system) {
        this.system = Objects.requireNonNull(system, "system");
    }

    @GetMapping("/status")
    @Operation(summary = "État du système",
            description = "File d'attente, dernières revues en échec, modèle de langage, sandbox et base de données.")
    public SystemStatusResponse status() {
        return SystemStatusResponse.from(system.status());
    }
}
