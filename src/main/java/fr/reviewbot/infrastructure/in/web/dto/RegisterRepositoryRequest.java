package fr.reviewbot.infrastructure.in.web.dto;

import fr.reviewbot.application.port.in.RegisterCommand;
import fr.reviewbot.domain.model.ModalEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Corps de la demande d'enregistrement d'un dépôt.
 *
 * @param platform      GITHUB, GITLAB ou BITBUCKET
 * @param fullName      nom complet, par exemple "acme/shop"
 * @param cloneUrl      URL de clonage, en https obligatoirement
 * @param apiToken      jeton d'accès à la plateforme (facultatif)
 * @param webhookSecret secret du webhook (facultatif : ReviewBot en génère un et le renvoie une seule fois)
 */
public record RegisterRepositoryRequest(
        @NotNull ModalEnum.Platform platform,
        @NotBlank @Size(max = 255) @Pattern(regexp = "^[\\w.-]+(/[\\w.-]+)+$",
                message = "doit avoir la forme owner/repo") String fullName,
        @NotBlank @Size(max = 500) @Pattern(regexp = "^https://\\S+$",
                message = "doit être une URL https") String cloneUrl,
        @Size(max = 500) String apiToken,
        @Size(max = 200) String webhookSecret) {

    public RegisterCommand toCommand() {
        return new RegisterCommand(platform, fullName, cloneUrl, apiToken, webhookSecret);
    }
}
