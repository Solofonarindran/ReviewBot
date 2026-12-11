package fr.reviewbot.infrastructure.config;

import fr.reviewbot.infrastructure.out.llm.LlamaLanguageModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;

/**
     * Le modèle de langage local. Absent par défaut : il faut {@code reviewbot.llm.enabled=true} pour l'activer
 * (sans lui, la revue ne produit aucun problème). Le fichier .gguf n'est chargé qu'à la première revue.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "reviewbot.llm.enabled", havingValue = "true")
class LlmConfig {

    @Bean(destroyMethod = "close")
    LlamaLanguageModel languageModel(@Value("${reviewbot.models:models}") String models,
                                     @Value("${reviewbot.llm.context-size:4096}") int contextSize,
                                     @Value("${reviewbot.llm.threads:0}") int threads,
                                     @Value("${reviewbot.llm.max-tokens:600}") int maxTokens) {
        return new LlamaLanguageModel(Path.of(models), contextSize, threads, maxTokens);
    }
}
