package fr.reviewbot.infrastructure.config;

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

import fr.reviewbot.service.TestAnalysis;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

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
        var analysis = context.getBean(ReviewAnalysis.class);
        assertInstanceOf(CompositeAnalysis.class, analysis);
        var parts = ((CompositeAnalysis) analysis).parts();
        assertEquals(2, parts.size());
        assertInstanceOf(StaticAnalysis.class, parts.getFirst());
        assertInstanceOf(TestAnalysis.class, parts.get(1));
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
