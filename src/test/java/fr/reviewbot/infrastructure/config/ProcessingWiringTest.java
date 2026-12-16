package fr.reviewbot.infrastructure.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.reviewbot.application.port.in.ProcessJobs;
import fr.reviewbot.application.port.out.PullRequestSource;
import fr.reviewbot.application.port.out.ReviewAnalysis;
import fr.reviewbot.application.port.out.ReviewConfigParser;
import fr.reviewbot.service.JobRunner;
import fr.reviewbot.service.CompositeAnalysis;
import fr.reviewbot.service.StaticAnalysis;
import fr.reviewbot.infrastructure.out.PlatformRouter;
import fr.reviewbot.infrastructure.out.SnakeYamlReviewConfigParser;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/** Vérifie le câblage du traitement des tâches : les beans existent, et les workers sont éteints en test. */
@SpringBootTest
@ActiveProfiles("test")
class ProcessingWiringTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void theJobRunnerIsWired() {
        assertNotNull(context.getBean(ProcessJobs.class));
        assertTrue(context.getBean(ProcessJobs.class) instanceof JobRunner);
    }

    @Test
    void theDefaultCollaboratorsAreWired() {
        assertTrue(context.getBean(PullRequestSource.class) instanceof PlatformRouter);
        assertTrue(context.getBean(ReviewConfigParser.class) instanceof SnakeYamlReviewConfigParser);
        var analysis = context.getBean(ReviewAnalysis.class);
        assertTrue(analysis instanceof CompositeAnalysis);
        var parts = ((CompositeAnalysis) analysis).parts();
        assertEquals(1, parts.size());
        assertTrue(parts.get(0) instanceof StaticAnalysis);
    }

    @Test
    void settingsHaveTheirDefaults() {
        var settings = context.getBean(JobRunner.Settings.class);

        assertEquals(3, settings.maxAttempts());
        assertEquals(Duration.ofSeconds(600), settings.lockDuration());
    }

    @Test
    void noWorkerStartsInTheTestProfile() {
        assertTrue(context.getBeansOfType(WorkerPool.class).isEmpty());
    }
}
