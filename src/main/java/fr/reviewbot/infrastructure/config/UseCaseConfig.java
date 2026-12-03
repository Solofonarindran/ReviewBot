package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.in.FlagFindings;
import fr.reviewbot.application.port.in.ManageRepositories;
import fr.reviewbot.application.port.in.QueryReviews;
import fr.reviewbot.application.port.in.ReceivePullRequest;
import fr.reviewbot.application.port.out.*;
import fr.reviewbot.service.FlagService;
import fr.reviewbot.service.PullRequestService;
import fr.reviewbot.service.RepositoryService;
import fr.reviewbot.service.ReviewQueryService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionOperations;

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
    QueryReviews queryReviews(ReviewStore reviews, AnalysisRunStore runs, FindingStore findings) {
        return new ReviewQueryService(reviews, runs, findings);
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
