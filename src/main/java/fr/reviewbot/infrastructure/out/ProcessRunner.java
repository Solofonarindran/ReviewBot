package fr.reviewbot.infrastructure.out;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Lance un processus externe avec un environnement choisi, un temps maximal et une sortie bornée.
 * À l'expiration (ou si le thread est interrompu), le processus et tous ses descendants sont tués.
 */
final class ProcessRunner {

    /**
     * @param exitCode code de sortie, -1 si le processus a été tué à l'expiration
     * @param output   sortie standard et d'erreur mêlées, tronquée à la taille maximale
     * @param timedOut vrai si le temps est écoulé
     * @param elapsed  durée réelle
     */
    record Result(int exitCode, String output, boolean timedOut, Duration elapsed) {
    }

    private ProcessRunner() {
    }

    /**
     * @param environment seules variables d'environnement du processus (celles de l'application ne sont pas reprises)
     * @throws IOException          si le programme est introuvable ou ne démarre pas
     * @throws InterruptedException si le thread est interrompu : le processus est tué avant de relancer
     */
    static Result run(List<String> command, Path directory, Map<String, String> environment, Duration timeout,
                      int maxOutputBytes) throws IOException, InterruptedException {
        var builder = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true);
        builder.environment().clear();
        builder.environment().putAll(environment);
        long start = System.nanoTime();
        Process process = builder.start();
        process.getOutputStream().close();
        var collector = new Collector(process.getInputStream(), maxOutputBytes);
        Thread reader = Thread.ofVirtual().name("process-output").start(collector);
        boolean finished;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            kill(process);
            throw e;
        }
        if (!finished) {
            kill(process);
            process.waitFor();
        }
        reader.join(Duration.ofSeconds(2));
        if (reader.isAlive()) {
            process.getInputStream().close();
            reader.join(Duration.ofSeconds(1));
        }
        return new Result(finished ? process.exitValue() : -1, collector.text(), !finished,
                Duration.ofNanos(System.nanoTime() - start));
    }

    private static void kill(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    /** Lit la sortie sans jamais bloquer le processus : au-delà de la limite, on lit mais on jette. */
    private static final class Collector implements Runnable {

        private final InputStream stream;
        private final int max;
        private final ByteArrayOutputStream kept = new ByteArrayOutputStream();
        private long dropped;

        Collector(InputStream stream, int max) {
            this.stream = stream;
            this.max = max;
        }

        @Override
        public void run() {
            byte[] buffer = new byte[8192];
            try {
                int read;
                while ((read = stream.read(buffer)) >= 0) {
                    append(buffer, read);
                }
            } catch (IOException e) {
                // Flux fermé après l'arrêt du processus : la sortie lue jusque-là est conservée.
            }
        }

        private synchronized void append(byte[] buffer, int read) {
            int room = Math.max(0, max - kept.size());
            int taken = Math.min(room, read);
            kept.write(buffer, 0, taken);
            dropped += read - taken;
        }

        synchronized String text() {
            String text = kept.toString(StandardCharsets.UTF_8);
            return dropped == 0 ? text : text + "\n[... sortie tronquée : " + dropped + " octets ignorés]";
        }
    }
}

