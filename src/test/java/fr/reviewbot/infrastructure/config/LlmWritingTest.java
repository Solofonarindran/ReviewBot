package fr.reviewbot.infrastructure.config;

import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.reviewbot.application.port.out.LanguageModel;
import fr.reviewbot.application.port.out.ReviewAnalysis;
import fr.reviewbot.service.CompositeAnalysis;
import fr.reviewbot.infrastructure.out.llm.LlamaLanguageModel;
import fr.reviewbot.infrastructure.out.llm.LlmReviewAnalysis;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/** Avec reviewbot.llm.enabled=true, l'analyse du LLM s'ajoute à l'analyse statique. Le fichier du modèle n'est pas ouvert ici. */
@SpringBootTest(properties = {"reviewbot.llm.enabled=true", "reviewbot.models=models-qui-nexiste-pas"})
@ActiveProfiles("test")
class LlmWiringTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void theLlmAnalysisIsAddedToTheStaticOne() {
        var parts = ((CompositeAnalysis) context.getBean(ReviewAnalysis.class)).parts();
        assertTrue(parts.get(parts.size() - 1) instanceof LlmReviewAnalysis);
        assertTrue(context.getBean(LanguageModel.class) instanceof LlamaLanguageModel);
    }
}