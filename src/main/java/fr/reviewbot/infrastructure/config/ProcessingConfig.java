package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.in.ProcessJobs;
import fr.reviewbot.application.port.out.*;
import fr.reviewbot.infrastructure.out.GitHubCommentPublisher;
import fr.reviewbot.infrastructure.out.llm.LlmReviewAnalysis;
import fr.reviewbot.service.JobRunner;
import fr.reviewbot.service.NoAnalysis;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.infrastructure.out.GitHubPullRequestSource;
import fr.reviewbot.infrastructure.out.PlatformRouter;
import fr.reviewbot.infrastructure.out.SnakeYamlReviewConfigParser;
import fr.reviewbot.service.ReviewPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionOperations;


import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/** Câble le traitement des tâches : lecture de la PR, configuration, analyse. */
@Configuration(proxyBeanMethods = false)
class ProcessingConfig {

    @Bean
    PullRequestSource pullRequestSource(@Value("${reviewbot.github.api-url:https://api.github.com}") String githubUrl) {
        return new PlatformRouter(Map.of(ModalEnum.Platform.GITHUB, new GitHubPullRequestSource(githubUrl)));
    }
    @Bean
    CommentPublisher commentPublisher(
            @Value("${reviewbot.github.api-url:https://api.github.com}") String githubUrl) {
        return new GitHubCommentPublisher(githubUrl);
    }

    @Bean
    ReviewConfigParser reviewConfigParser() {
        return new SnakeYamlReviewConfigParser();
    }

    /** Avec le modèle de langage (reviewbot.llm.enabled=true) : relecture par le LLM ; sinon, aucune analyse. */
    @Bean
    ReviewAnalysis reviewAnalysis(Optional<LanguageModel> model,
                                  @Value("${reviewbot.llm.chunk-chars:5000}") int chunkChars,
                                  @Value("${reviewbot.llm.max-calls:8}") int maxCalls) {
        return model
                .<ReviewAnalysis>map(llm -> new LlmReviewAnalysis(llm, new LlmReviewAnalysis.Settings(chunkChars, maxCalls)))
                .orElseGet(NoAnalysis::new);
    }

    @Bean
    JobRunner.Settings jobSettings(@Value("${reviewbot.worker.max-attempts:3}") int maxAttempts,
                                   @Value("${reviewbot.worker.lock-seconds:600}") long lockSeconds) {
        return new JobRunner.Settings(maxAttempts, Duration.ofSeconds(lockSeconds));
    }

    @Bean
    ProcessJobs processJobs(JobQueueStore queue, ReviewStore reviews, RepositoryStore repositories,
                            FindingStore findings, PullRequestSource source, ReviewConfigParser parser,
                            ReviewAnalysis analysis, SecretCipher cipher, CommentPublisher commentPublisher,
                            PostedCommentStore comments, TransactionOperations transactions, Clock clock,
                            JobRunner.Settings settings) {
        return new JobRunner(queue, reviews, repositories, findings, source, parser, analysis, cipher,
                new ReviewPublisher(commentPublisher, comments), new SpringTransaction(transactions), clock, settings);
    }
}

