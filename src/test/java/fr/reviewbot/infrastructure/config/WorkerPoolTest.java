package fr.reviewbot.infrastructure.config;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class WorkerPoolTest {

    private static final Duration FAST = Duration.ofMillis(5);
    private static final Duration NEVER = Duration.ofHours(1);

    @Test
    void concurrencyMustBePositive() {
        assertThrows(IllegalArgumentException.class,
                () -> new WorkerPool(0, FAST, NEVER, name -> false, () -> { }));
    }

    @Test
    void workersRunUnderTheirOwnNames() throws InterruptedException {
        Set<String> names = ConcurrentHashMap.newKeySet();
        var seen = new CountDownLatch(2);
        try (var pool = new WorkerPool(2, FAST, NEVER, name -> {
            if (names.add(name)) {
                seen.countDown();
            }
            return false;
        }, () -> { })) {
            pool.start();

            assertTrue(seen.await(5, TimeUnit.SECONDS));
            assertEquals(Set.of("worker-1", "worker-2"), names);
            assertTrue(pool.isRunning());
        }
    }

    @Test
    void aDatabaseErrorIsLoggedAndTheWorkerKeepsGoing() throws InterruptedException {
        var calls = new AtomicInteger();
        var enough = new CountDownLatch(3);
        try (var pool = new WorkerPool(1, FAST, NEVER, name -> {
            calls.incrementAndGet();
            enough.countDown();
            throw new SQLException("base indisponible");
        }, () -> { })) {
            pool.start();

            assertTrue(enough.await(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void aBugStopsTheLoopButTheWorkerIsRestarted() throws InterruptedException {
        var calls = new AtomicInteger();
        var restarted = new CountDownLatch(3);
        try (var pool = new WorkerPool(1, FAST, NEVER, name -> {
            restarted.countDown();
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("bug");
            }
            return false;
        }, () -> { })) {
            pool.start();

            assertTrue(restarted.await(5, TimeUnit.SECONDS));
            assertTrue(pool.isRunning());
        }
    }

    @Test
    void anInterruptionEndsTheLoopWithoutRestart() throws InterruptedException {
        var calls = new AtomicInteger();
        try (var pool = new WorkerPool(1, FAST, NEVER, name -> {
            calls.incrementAndGet();
            throw new InterruptedException("arrêt");
        }, () -> { })) {
            pool.start();
            Thread.sleep(100);

            assertEquals(1, calls.get());
        }
    }

    @Test
    void maintenanceRunsPeriodically() throws InterruptedException {
        var runs = new CountDownLatch(2);
        try (var pool = new WorkerPool(1, NEVER, FAST, name -> false, runs::countDown)) {
            pool.start();

            assertTrue(runs.await(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void aDatabaseErrorInMaintenanceDoesNotStopIt() throws InterruptedException {
        var runs = new CountDownLatch(2);
        try (var pool = new WorkerPool(1, NEVER, FAST, name -> false, () -> {
            runs.countDown();
            throw new SQLException("base indisponible");
        })) {
            pool.start();

            assertTrue(runs.await(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void closeStopsEverythingAndIsRepeatable() throws InterruptedException {
        var calls = new AtomicInteger();
        var pool = new WorkerPool(1, FAST, NEVER, name -> {
            calls.incrementAndGet();
            return false;
        }, () -> { });
        pool.start();
        pool.start();

        pool.close();
        pool.close();
        int after = calls.get();
        Thread.sleep(50);

        assertFalse(pool.isRunning());
        assertEquals(after, calls.get());
    }

    @Test
    void aBusyWorkerKeepsWorkingWithoutPausing() throws InterruptedException {
        var calls = new AtomicInteger();
        var enough = new CountDownLatch(50);
        try (var pool = new WorkerPool(1, NEVER, NEVER, name -> {
            calls.incrementAndGet();
            enough.countDown();
            return true;
        }, () -> { })) {
            pool.start();

            assertTrue(enough.await(5, TimeUnit.SECONDS));
        }
    }
}

