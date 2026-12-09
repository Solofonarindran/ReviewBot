package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.in.ProcessJobs;
import fr.reviewbot.application.port.out.PullRequestSource;
import fr.reviewbot.application.port.out.ReviewAnalysis;
import fr.reviewbot.application.port.out.ReviewConfigParser;
import fr.reviewbot.infrastructure.out.PlatformRouter;
import fr.reviewbot.infrastructure.out.SnakeYamlReviewConfigParser;
import fr.reviewbot.service.JobRunner;
import fr.reviewbot.service.NoAnalysis;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/** Vérifie le câblage du traitement des tâches : les beans existent, et les workers sont éteints en test. */
@SpringBootTest
@ActiveProfiles("test")
class ProcessingWiringTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void theJobRunnerIsWired() {
        assertNotNull(context.getBean(ProcessJobs.class));
        assertInstanceOf(JobRunner.class, context.getBean(ProcessJobs.class));
    }

    @Test
    void theDefaultCollaboratorsAreWired() {
        assertInstanceOf(PlatformRouter.class, context.getBean(PullRequestSource.class));
        assertInstanceOf(SnakeYamlReviewConfigParser.class, context.getBean(ReviewConfigParser.class));
        assertInstanceOf(NoAnalysis.class, context.getBean(ReviewAnalysis.class));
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
