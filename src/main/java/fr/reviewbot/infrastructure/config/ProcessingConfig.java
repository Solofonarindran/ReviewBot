package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.in.ProcessJobs;
import fr.reviewbot.application.port.out.*;
import fr.reviewbot.infrastructure.out.*;
import fr.reviewbot.infrastructure.out.llm.LlmReviewAnalysis;
import fr.reviewbot.service.*;
import fr.reviewbot.domain.model.ModalEnum;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionOperations;



import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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

    /**
     * Les analyses réunies : Checkstyle et PMD (éteints avec reviewbot.static.enabled=false), puis le modèle de
     * langage s'il est activé (reviewbot.llm.enabled=true).
     */
    @Bean
    ReviewAnalysis reviewAnalysis(PullRequestSource source, Optional<LanguageModel> model,
                                  @Value("${reviewbot.static.enabled:true}") boolean staticEnabled,
                                  @Value("${reviewbot.static.max-files:30}") int maxFiles,
                                  @Value("${reviewbot.static.max-file-bytes:200000}") int maxFileBytes,
                                  @Value("${reviewbot.test.enabled:true}") boolean testsEnabled,
                                  @Value("${reviewbot.test.maven:mvn}") String maven,
                                  @Value("${reviewbot.test.maven-home:}") String mavenHome,
                                  @Value("${reviewbot.test.java-home:}") String javaHome,
                                  @Value("${reviewbot.test.local-repository:${user.home}/.m2/repository}") String localRepository,
                                  @Value("${reviewbot.test.jacoco-version:0.8.14}") String jacocoVersion,
                                  @Value("${reviewbot.test.timeout-seconds:600}") long testTimeoutSeconds,
                                  @Value("${reviewbot.bytecode.enabled:true}") boolean bytecodeEnabled,
                                  @Value("${reviewbot.spotbugs.version:4.9.8.1}") String spotbugsVersion,
                                  @Value("${reviewbot.errorprone.jar:}") String errorProneJar,
                                  @Value("${reviewbot.bytecode.timeout-seconds:600}") long bytecodeTimeoutSeconds,
                                  RepositoryCloner cloner, SandboxPort sandbox, AnalysisRunStore runs, Clock clock,
                                  @Value("${reviewbot.llm.chunk-chars:5000}") int chunkChars,
                                  @Value("${reviewbot.llm.max-calls:8}") int maxCalls) {
        List<ReviewAnalysis> parts = new ArrayList<>();
        if (staticEnabled) {
            parts.add(new StaticAnalysis(source, List.of(new CheckstyleChecker(), CheckstyleChecker.javadoc(), new PmdChecker()),
                    new StaticAnalysis.Settings(maxFiles, maxFileBytes)));
        }
        if (testsEnabled) {
            parts.add(new TestAnalysis(cloner, sandbox, runs, clock, new TestAnalysis.Settings(maven, mavenHome,
                    javaHome, Path.of(localRepository), jacocoVersion, Duration.ofSeconds(testTimeoutSeconds))));
        }
        if (bytecodeEnabled) {
            parts.add(new BytecodeAnalysis(cloner, sandbox, runs, clock, new BytecodeAnalysis.Settings(maven,
                    mavenHome, javaHome, Path.of(localRepository), spotbugsVersion, errorProneJar,
                    Duration.ofSeconds(bytecodeTimeoutSeconds))));
        }
        model.ifPresent(llm -> parts.add(new LlmReviewAnalysis(llm, new LlmReviewAnalysis.Settings(chunkChars, maxCalls))));
        return new CompositeAnalysis(parts);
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

