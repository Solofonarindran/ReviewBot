package fr.reviewbot.infrastructure.config;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
        * Fait tourner N boucles de travail (une thread virtuelle chacune) plus une boucle d'entretien qui libère
        * les tâches dont le verrou a expiré (worker mort en cours de route).
        *
        * <p>Seules les erreurs attendues sont interceptées dans les boucles : base de données inaccessible
 * ({@link SQLException}, on journalise et on réessaie au tour suivant) et arrêt demandé
 * ({@link InterruptedException}, la boucle se termine). Une erreur de programmation n'est pas interceptée :
        * elle arrête la thread, mais le gestionnaire d'exceptions non interceptées la journalise puis relance
        * une boucle identique, si le pool tourne encore. La tâche en cours reste verrouillée jusqu'à l'expiration de
 * son verrou, puis est reprise ou marquée en échec : un bug ne bloque donc pas les autres tâches.
 */
public final class WorkerPool implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(WorkerPool.class.getName());

    /** Un tour de travail : renvoie vrai s'il y avait quelque chose à faire. */
    @FunctionalInterface
    public interface Work {
        boolean runOnce(String workerName) throws SQLException, InterruptedException, IOException;
    }

    /** Entretien périodique de la file. */
    @FunctionalInterface
    public interface Maintenance {
        void run() throws SQLException;
    }

    private final int concurrency;
    private final Duration poll;
    private final Duration maintenanceEvery;
    private final Work work;
    private final Maintenance maintenance;
    private final List<Thread> threads = new ArrayList<>();
    private volatile boolean running;

    public WorkerPool(int concurrency, Duration poll, Duration maintenanceEvery, Work work, Maintenance maintenance) {
        if (concurrency < 1) {
            throw new IllegalArgumentException("concurrency doit être au moins 1");
        }
        this.concurrency = concurrency;
        this.poll = Objects.requireNonNull(poll, "poll");
        this.maintenanceEvery = Objects.requireNonNull(maintenanceEvery, "maintenanceEvery");
        this.work = Objects.requireNonNull(work, "work");
        this.maintenance = Objects.requireNonNull(maintenance, "maintenance");
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        for (int i = 1; i <= concurrency; i++) {
            String name = "worker-" + i;
            spawn(name, () -> workLoop(name));
        }
        spawn("worker-maintenance", this::maintenanceLoop);
    }

    public boolean isRunning() {
        return running;
    }

    /** Lance une boucle dans une thread virtuelle ; si elle meurt d'une erreur inattendue, elle est relancée. */
    private synchronized void spawn(String name, Runnable loop) {
        Thread thread = Thread.ofVirtual()
                .name(name)
                .uncaughtExceptionHandler((dead, error) -> {
                    LOG.log(Level.SEVERE, name + " : arrêt inattendu", error);
                    respawn(dead, name, loop);
                })
                .unstarted(loop);
        threads.add(thread);
        thread.start();
    }

    private synchronized void respawn(Thread dead, String name, Runnable loop) {
        threads.remove(dead);
        if (running) {
            spawn(name, loop);
        }
    }

    private void workLoop(String name) {
        while (running) {
            boolean didWork;
            try {
                didWork = work.runOnce(name);
            } catch (SQLException e) {
                LOG.log(Level.WARNING, name + " : erreur de base de données", e);
                didWork = false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            if (!didWork && !pause(poll)) {
                return;
            }
        }
    }

    private void maintenanceLoop() {
        while (running) {
            if (!pause(maintenanceEvery)) {
                return;
            }
            try {
                maintenance.run();
            } catch (SQLException e) {
                LOG.log(Level.WARNING, "Entretien de la file : erreur de base de données", e);
            }
        }
    }

    /** Attend ; renvoie faux si on a été interrompu (arrêt demandé). */
    private boolean pause(Duration duration) {
        try {
            Thread.sleep(duration);
            return running;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Arrête les boucles et attend leur fin. */
    @Override
    public void close() {
        List<Thread> toStop;
        synchronized (this) {
            running = false;
            toStop = List.copyOf(threads);
            threads.clear();
        }
        toStop.forEach(Thread::interrupt);
        for (Thread thread : toStop) {
            try {
                thread.join(Duration.ofSeconds(10));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
