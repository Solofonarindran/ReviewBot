package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.out.RepositoryCloner;
import fr.reviewbot.application.port.out.SandboxPort;
import fr.reviewbot.infrastructure.out.BubblewrapSandbox;
import fr.reviewbot.infrastructure.out.GitRepositoryCloner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Récupération du code (git) et exécution isolée (bubblewrap) des outils qui lancent le code d'une PR.
 * La vérification de bubblewrap n'a lieu qu'au premier usage ou au premier affichage de l'écran de statut.
 */
@Configuration(proxyBeanMethods = false)
class SandboxConfig {

    @Bean
    SandboxPort sandboxPort(@Value("${reviewbot.sandbox.bwrap:bwrap}") String bwrap,
                            @Value("${reviewbot.sandbox.prlimit:prlimit}") String prlimit,
                            @Value("${reviewbot.sandbox.cpu-seconds:600}") long cpuSeconds,
                            @Value("${reviewbot.sandbox.memory-mb:16384}") long memoryMegabytes,
                            @Value("${reviewbot.sandbox.file-mb:1024}") long fileMegabytes,
                            @Value("${reviewbot.sandbox.max-output-bytes:65536}") int maxOutputBytes) {
        return new BubblewrapSandbox(new BubblewrapSandbox.Settings(bwrap, prlimit, cpuSeconds,
                memoryMegabytes << 20, fileMegabytes << 20, maxOutputBytes));
    }

    @Bean
    RepositoryCloner repositoryCloner(@Value("${reviewbot.clone.git:git}") String git,
                                      @Value("${reviewbot.clone.timeout-seconds:120}") long timeoutSeconds,
                                      @Value("${reviewbot.clone.schemes:https}") String schemes) {
        var allowed = Arrays.stream(schemes.split(",")).map(String::strip).filter(s -> !s.isEmpty())
                .map(String::toLowerCase).collect(Collectors.toSet());
        return new GitRepositoryCloner(new GitRepositoryCloner.Settings(git, Duration.ofSeconds(timeoutSeconds),
                allowed));
    }
}
