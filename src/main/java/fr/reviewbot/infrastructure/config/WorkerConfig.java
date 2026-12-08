package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.in.ProcessJobs;
import fr.reviewbot.application.port.out.JobQueueStore;
import fr.reviewbot.service.JobRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.time.Duration;

/** Démarre les workers. Désactivé avec le profil "test" : les tests pilotent le traitement à la main. */
/** Démarre les workers. Désactivé avec le profil "test" : les tests pilotent le traitement à la main. */
@Configuration(proxyBeanMethods = false)
@Profile("!test")
class WorkerConfig {

    @Bean(initMethod = "start", destroyMethod = "close")
    WorkerPool workerPool(ProcessJobs jobs, JobQueueStore queue, JobRunner.Settings settings,
                          @Value("${reviewbot.worker.concurrency:2}") int concurrency,
                          @Value("${reviewbot.worker.poll-millis:1000}") long pollMillis) {
        return new WorkerPool(concurrency, Duration.ofMillis(pollMillis), Duration.ofSeconds(60),
                jobs::runNext, () -> {
                    try {
                        queue.releaseExpired(settings.maxAttempts());
                    } catch (InterruptedException e) {
                        throw new RuntimeException(e);
                    }
        });
    }
}