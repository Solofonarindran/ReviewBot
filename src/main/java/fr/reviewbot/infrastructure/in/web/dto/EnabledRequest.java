package fr.reviewbot.infrastructure.in.web.dto;

import jakarta.validation.constraints.NotNull;

/** Corps de la demande d'activation ou de désactivation d'un dépôt. */
public record EnabledRequest(@NotNull Boolean enabled) {
}
