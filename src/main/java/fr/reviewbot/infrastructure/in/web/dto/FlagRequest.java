package fr.reviewbot.infrastructure.in.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Corps d'un signalement "faux positif".
 *
 * @param flaggedBy personne qui signale
 * @param reason    raison (facultative)
 */
public record FlagRequest(
        @NotBlank @Size(max = 255) String flaggedBy,
        @Size(max = 1000) String reason) {
}
