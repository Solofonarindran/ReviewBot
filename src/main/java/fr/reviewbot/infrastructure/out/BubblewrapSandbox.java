package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.SandboxPort;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Isole une commande avec bubblewrap ({@code bwrap}) : aucun réseau, processus et IPC séparés, racine en lecture
 * seule dont {@code /home}, {@code /root}, {@code /mnt} et {@code /media} sont masqués, {@code /tmp} vide, aucune
 * capacité, environnement vide. {@code prlimit} borne le temps processeur, la mémoire et la taille des fichiers ;
 * la durée maximale est surveillée par l'application, qui tue tout à l'expiration.
 */
public final class BubblewrapSandbox implements SandboxPort {

    /** Dossier de travail dans l'enceinte. */
    static final String WORK_DIRECTORY = "/tmp/work";

    private static final List<String> HIDDEN = List.of("/home", "/root", "/mnt", "/media");
    private static final Map<String, String> HOST_ENVIRONMENT = Map.of("PATH", "/usr/local/bin:/usr/bin:/bin");
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(15);

    /**
     * Réglages de l'isolation.
     *
     * @param bwrap          programme bubblewrap (nom ou chemin)
     * @param prlimit        programme prlimit ; vide pour ne pas limiter les ressources
     * @param cpuSeconds     temps processeur maximal, 0 pour aucune limite
     * @param memoryBytes    espace d'adressage maximal, 0 pour aucune limite (la JVM en réserve beaucoup : large)
     * @param fileBytes      taille maximale d'un fichier écrit, 0 pour aucune limite
     * @param maxOutputBytes taille maximale de la sortie conservée
     */
    public record Settings(String bwrap, String prlimit, long cpuSeconds, long memoryBytes, long fileBytes,
                           int maxOutputBytes) {

        public Settings {
            Objects.requireNonNull(bwrap, "bwrap");
            Objects.requireNonNull(prlimit, "prlimit");
            if (bwrap.isBlank()) {
                throw new IllegalArgumentException("bwrap est obligatoire");
            }
            if (cpuSeconds < 0 || memoryBytes < 0 || fileBytes < 0 || maxOutputBytes < 1) {
                throw new IllegalArgumentException("Limites invalides");
            }
        }

        /** Réglages par défaut : 10 min de processeur, 16 Gio d'adresses, fichiers de 1 Gio, 64 Kio de sortie. */
        public static Settings defaults() {
            return new Settings("bwrap", "prlimit", 600, 16L << 30, 1L << 30, 64 * 1024);
        }
    }

    private final Settings settings;
    private boolean probed;
    private String problem = "";

    public BubblewrapSandbox(Settings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public boolean available() {
        return problem().isEmpty();
    }

    @Override
    public String state() {
        String reason = problem();
        return reason.isEmpty() ? "bubblewrap opérationnel (sans réseau, système en lecture seule)" : reason;
    }

    @Override
    public Result run(Command command) throws IOException, InterruptedException {
        Objects.requireNonNull(command, "command");
        String reason = problem();
        if (!reason.isEmpty()) {
            throw new IOException("Sandbox indisponible : " + reason);
        }
        if (!Files.isDirectory(command.directory())) {
            throw new IOException("Dossier de travail introuvable : " + command.directory());
        }
        return execute(command);
    }

    private Result execute(Command command) throws IOException, InterruptedException {
        var result = ProcessRunner.run(commandLine(command), command.directory(), HOST_ENVIRONMENT,
                command.timeout(), settings.maxOutputBytes());
        return new Result(result.timedOut() ? Outcome.TIMEOUT : Outcome.COMPLETED, result.exitCode(),
                result.output(), result.elapsed());
    }

    /** La ligne de commande complète : limites, puis bubblewrap, puis la commande demandée. */
    List<String> commandLine(Command command) {
        List<String> line = new ArrayList<>();
        if (!settings.prlimit().isBlank()) {
            line.add(settings.prlimit());
            line.add("--core=0");
            addLimit(line, "--cpu", settings.cpuSeconds());
            addLimit(line, "--as", settings.memoryBytes());
            addLimit(line, "--fsize", settings.fileBytes());
        }
        line.add(settings.bwrap());
        line.addAll(List.of("--unshare-all", "--die-with-parent", "--new-session", "--cap-drop", "ALL", "--clearenv",
                "--setenv", "PATH", "/usr/local/bin:/usr/bin:/bin", "--setenv", "HOME", "/tmp",
                "--setenv", "LANG", "C.UTF-8",
                "--ro-bind", "/", "/", "--dev", "/dev", "--proc", "/proc"));
        for (String hidden : HIDDEN) {
            if (Files.isDirectory(Path.of(hidden))) {
                line.addAll(List.of("--tmpfs", hidden));
            }
        }
        line.addAll(List.of("--tmpfs", "/tmp",
                command.writable() ? "--bind" : "--ro-bind", command.directory().toAbsolutePath().toString(),
                WORK_DIRECTORY));
        for (Mount mount : command.mounts()) {
            line.addAll(List.of("--ro-bind", mount.source().toAbsolutePath().toString(), mount.target()));
        }
        line.addAll(List.of("--chdir", WORK_DIRECTORY));
        line.addAll(command.arguments());
        return line;
    }

    private static void addLimit(List<String> line, String option, long value) {
        if (value > 0) {
            line.add(option + "=" + value);
        }
    }

    /** Vérifie une fois (puis mémorise) que l'isolation fonctionne vraiment ; "" si oui, sinon la raison. */
    private synchronized String problem() {
        if (!probed) {
            try {
                problem = probe();
                probed = true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "Vérification interrompue";
            }
        }
        return problem;
    }

    private String probe() throws InterruptedException {
        var command = new Command(Path.of(System.getProperty("java.io.tmpdir")), List.of("true"), PROBE_TIMEOUT);
        try {
            var result = execute(command);
            if (result.outcome() == Outcome.TIMEOUT) {
                return "bubblewrap ne répond pas (15 s)";
            }
            if (result.exitCode() == 126 || result.exitCode() == 127) {
                return "bubblewrap ou prlimit introuvable : " + firstLine(result.output());
            }
            if (result.exitCode() != 0) {
                return "bubblewrap ne démarre pas : " + firstLine(result.output())
                        + " (les espaces de noms utilisateur sont peut-être désactivés)";
            }
            return "";
        } catch (IOException e) {
            return "bubblewrap ou prlimit introuvable : " + e.getMessage();
        }
    }

    private static String firstLine(String text) {
        String line = text.strip().lines().findFirst().orElse("aucune sortie");
        return line.length() > 200 ? line.substring(0, 200) : line;
    }
}

