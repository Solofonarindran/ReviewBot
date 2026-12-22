package fr.reviewbot.application.port.out;

import fr.reviewbot.domain.model.ModalEnum;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Port sortant : exécuter une commande non fiable (build, tests d'une PR) dans une enceinte isolée :
 * sans réseau, avec un système de fichiers en lecture seule, des limites de temps et de ressources.
 */
public interface SandboxPort {

    /**
     * Un dossier de l'hôte rendu visible, en lecture seule, dans l'enceinte (par exemple un dépôt Maven local).
     *
     * @param source dossier de l'hôte
     * @param target emplacement dans l'enceinte, sous {@code /tmp/}
     */
    record Mount(Path source, String target) {

        public Mount {
            Objects.requireNonNull(source, "source");
            if (target == null || !target.startsWith("/tmp/") || target.contains("..")) {
                throw new IllegalArgumentException("target doit être un chemin sous /tmp/ : " + target);
            }
        }
    }

    /**
     * La commande à exécuter.
     *
     * @param directory dossier de travail de l'hôte, visible dans l'enceinte sous {@code /tmp/work}
     * @param arguments programme et arguments (le programme ne commence pas par « - »)
     * @param timeout   durée maximale, après quoi tout est tué
     * @param writable  vrai pour que la commande puisse écrire dans {@code directory} (compilation, rapports)
     * @param mounts    autres dossiers visibles en lecture seule
     */
    record Command(Path directory, List<String> arguments, Duration timeout, boolean writable, List<Mount> mounts) {

        public Command {
            Objects.requireNonNull(directory, "directory");
            arguments = List.copyOf(arguments);
            if (arguments.isEmpty() || arguments.get(0).isBlank() || arguments.get(0).startsWith("-")) {
                throw new IllegalArgumentException("Il faut un programme à exécuter");
            }
            Objects.requireNonNull(timeout, "timeout");
            if (timeout.isZero() || timeout.isNegative()) {
                throw new IllegalArgumentException("timeout doit être positif");
            }
            mounts = List.copyOf(mounts);
        }

        /** Commande en lecture seule, sans dossier supplémentaire. */
        public Command(Path directory, List<String> arguments, Duration timeout) {
            this(directory, arguments, timeout, false, List.of());
        }
    }

    /** Comment la commande s'est terminée. */
    enum Outcome {
        /** Elle s'est arrêtée d'elle-même, avec succès ou non. */
        COMPLETED,
        /** Elle a dépassé son temps et a été tuée. */
        TIMEOUT
    }

    /**
     * Le résultat d'une commande.
     *
     * @param outcome  terminée ou expirée
     * @param exitCode code de sortie (-1 si expirée)
     * @param output   sortie standard et d'erreur mêlées, tronquée si trop longue
     * @param duration durée réelle
     */
    record Result(Outcome outcome, int exitCode, String output, Duration duration) {

        public Result {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(output, "output");
            Objects.requireNonNull(duration, "duration");
        }

        /** Vrai si la commande s'est terminée avec le code 0. */
        public boolean succeeded() {
            return outcome == Outcome.COMPLETED && exitCode == 0;
        }

        /** Le statut à enregistrer pour l'exécution d'outil correspondante. */
        public ModalEnum.RunStatus toRunStatus() {
            if (outcome == Outcome.TIMEOUT) {
                return ModalEnum.RunStatus.TIMEOUT;
            }
            return exitCode == 0 ? ModalEnum.RunStatus.OK : ModalEnum.RunStatus.FAILED;
        }
    }

    /** Vrai si l'isolation fonctionne sur cette machine (vérifié une fois, puis mémorisé). */
    boolean available();

    /** Une phrase qui dit si l'isolation fonctionne et, sinon, pourquoi. */
    String state();

    /**
     * Exécute la commande dans l'enceinte.
     *
     * @throws IOException          si l'isolation n'est pas disponible ou si le processus ne peut pas démarrer
     * @throws InterruptedException si le thread est interrompu : la commande est alors tuée
     */
    Result run(Command command) throws IOException, InterruptedException;
}
