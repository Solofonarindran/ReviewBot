package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.in.*;
import fr.reviewbot.application.port.out.*;
import fr.reviewbot.application.port.out.ReviewSearch;
import fr.reviewbot.infrastructure.out.GitHubConnectionProbe;
import fr.reviewbot.service.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionOperations;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Câble les cas d'usage : la couche application ne connaît pas Spring,
 * c'est ici (et seulement ici) qu'on lui donne ses dépendances.
 */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {

    @Bean
    ManageRepositories manageRepositories(RepositoryStore repositories, SecretCipher cipher, SecretGenerator secrets) {
        return new RepositoryService(repositories, cipher, secrets);
    }

    @Bean
    QueryReviews queryReviews(ReviewStore reviews, AnalysisRunStore runs, FindingStore findings,
                              ReviewSearch reviewSearch, FindingSearch findingSearch) {
        return new ReviewQueryService(reviews, runs, findings, reviewSearch, findingSearch);
    }
    @Bean
    ConnectionProbe connectionProbe(@Value("${reviewbot.github.api-url:https://api.github.com}") String githubUrl) {
        return new GitHubConnectionProbe(githubUrl);
    }

    @Bean
    TestConnection testConnection(RepositoryStore repositories, SecretCipher cipher, ConnectionProbe probe) {
        return new ConnectionCheck(repositories, cipher, probe);
    }

    /** L'état du système ; le modèle de langage n'existe que si reviewbot.llm.enabled=true. */
    @Bean
    QuerySystem querySystem(JobQueueStore queue, ReviewSearch reviews, RepositoryStore repositories,
                            Optional<LanguageModel> model,
                            @Value("${reviewbot.worker.concurrency:2}") int concurrency) {
        return new SystemStatusService(queue, reviews, repositories,
                new SystemStatusService.Environment(concurrency, model.isPresent(), bubblewrapInstalled()));
    }

    /** Vrai si l'exécutable {@code bwrap} se trouve dans un dossier du PATH. */
    private static boolean bubblewrapInstalled() {
        String path = System.getenv("PATH");
        if (path == null) {
            return false;
        }
        for (String directory : path.split(java.io.File.pathSeparator)) {
            if (!directory.isEmpty() && Files.isExecutable(Path.of(directory, "bwrap"))) {
                return true;
            }
        }
        return false;
    }

    @Bean
    FlagFindings flagFindings(FindingStore findings, FindingFlagStore flags) {
        return new FlagService(findings, flags);
    }

    @Bean
    ReceivePullRequest receivePullRequest(RepositoryStore repositories, ReviewStore reviews, JobQueueStore queue,
                                          SecretCipher cipher, TransactionOperations transactions) {
        return new PullRequestService(repositories, reviews, queue, cipher, new SpringTransaction(transactions));
    }
}
