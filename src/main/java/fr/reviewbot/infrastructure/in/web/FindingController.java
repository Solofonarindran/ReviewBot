package fr.reviewbot.infrastructure.in.web;

import fr.reviewbot.application.port.in.FlagFindings;
import fr.reviewbot.application.port.in.FlagResult;
import fr.reviewbot.infrastructure.in.web.dto.FlagRequest;
import fr.reviewbot.infrastructure.in.web.dto.FlagResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Objects;

@RestController
@RequestMapping("/api/findings")
@Tag(name = "Faux positifs", description = "Signaler un problème qui n'en est pas un")
public final class FindingController {

    private final FlagFindings flags;

    public FindingController(FlagFindings flags) {
        this.flags = Objects.requireNonNull(flags, "flags");
    }

    @PutMapping("/{id}/flag")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Signaler un faux positif", description = "Un problème ne peut être signalé qu'une fois.")
    public FlagResponse flag(@PathVariable long id, @Valid @RequestBody FlagRequest request) {
        FlagResult result;
        try {
            result = flags.flag(id, request.flaggedBy(), request.reason());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return switch (result) {
            case FlagResult.Flagged flagged -> FlagResponse.from(flagged.flag());
            case FlagResult.FindingNotFound ignored -> throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Problème introuvable : " + id);
            case FlagResult.AlreadyFlagged already -> throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Ce problème est déjà signalé par " + already.existing().flaggedBy());
        };
    }

    @DeleteMapping("/{id}/flag")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Retirer un signalement")
    public void unflag(@PathVariable long id) {
        boolean result;
        try {
            result = !flags.unflag(id);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (result) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Aucun signalement pour le problème " + id);
        }
    }
}

