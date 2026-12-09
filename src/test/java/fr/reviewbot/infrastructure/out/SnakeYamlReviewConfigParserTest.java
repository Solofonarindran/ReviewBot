package fr.reviewbot.infrastructure.out;

import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.ReviewConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SnakeYamlReviewConfigParserTest {

    private final SnakeYamlReviewConfigParser parser = new SnakeYamlReviewConfigParser();

    @Test
    void emptyOrBlankGivesDefaults() {
        assertEquals(ReviewConfig.defaults(), parser.parse(""));
        assertEquals(ReviewConfig.defaults(), parser.parse("  \n"));
        assertEquals(ReviewConfig.defaults(), parser.parse(null));
        assertEquals(ReviewConfig.defaults(), parser.parse("# rien que des commentaires\n"));
    }

    @Test
    void toolsCanBeDisabled() {
        ReviewConfig config = parser.parse("""
                tools:
                  spotbugs: false
                  checkstyle: true
                """);

        assertFalse(config.isEnabled(ModalEnum.Tool.SPOTBUGS));
        assertTrue(config.isEnabled(ModalEnum.Tool.CHECKSTYLE));
        assertTrue(config.isEnabled(ModalEnum.Tool.PMD));
        assertTrue(config.warnings().isEmpty());
    }

    @Test
    void toolNamesAreCaseInsensitive() {
        assertFalse(parser.parse("tools:\n  PMD: false\n").isEnabled(ModalEnum.Tool.PMD));
    }

    @Test
    void excludesAreRead() {
        ReviewConfig config = parser.parse("""
                exclude:
                  - "**/generated/**"
                  - src/test/**
                """);

        assertEquals(List.of("**/generated/**", "src/test/**"), config.excludes());
    }

    @Test
    void anInvalidGlobIsRefusedWithAWarning() {
        ReviewConfig config = parser.parse("exclude:\n  - \"[a\"\n  - \"src/test/**\"\n");

        assertEquals(List.of("src/test/**"), config.excludes());
        assertEquals(1, config.warnings().size());
        assertTrue(config.warnings().get(0).contains("[a"));
    }

    @Test
    void unknownToolIsWarnedAbout() {
        ReviewConfig config = parser.parse("tools:\n  sonar: false\n");

        assertEquals(List.of("Outil inconnu ignoré : sonar"), config.warnings());
        assertTrue(config.isEnabled(ModalEnum.Tool.PMD));
    }

    @Test
    void nonBooleanToolValueIsWarnedAbout() {
        ReviewConfig config = parser.parse("tools:\n  pmd: peut-être\n");

        assertTrue(config.isEnabled(ModalEnum.Tool.PMD));
        assertEquals(1, config.warnings().size());
        assertTrue(config.warnings().get(0).contains("pmd"));
    }

    @Test
    void unknownTopLevelKeyIsWarnedAbout() {
        ReviewConfig config = parser.parse("langue: fr\n");

        assertEquals(List.of("Clé inconnue ignorée : langue"), config.warnings());
    }

    @Test
    void wrongShapesAreWarnedAbout() {
        assertEquals(1, parser.parse("tools: oui\n").warnings().size());
        assertEquals(1, parser.parse("exclude: partout\n").warnings().size());
        assertEquals(1, parser.parse("exclude:\n  - 3\n").warnings().size());
        assertEquals(1, parser.parse("- une\n- liste\n").warnings().size());
    }

    @Test
    void brokenYamlNeverThrows() {
        ReviewConfig config = parser.parse("tools: [oups\n  : :\n");

        assertEquals(1, config.warnings().size());
        assertTrue(config.isEnabled(ModalEnum.Tool.CHECKSTYLE));
    }

    @Test
    void javaObjectTagsAreNotInstantiated() {
        ReviewConfig config = parser.parse("tools: !!javax.script.ScriptEngineManager [!!java.net.URL [\"http://x\"]]\n");

        assertEquals(1, config.warnings().size());
    }

    @Test
    void aliasBombIsRefused() {
        StringBuilder yaml = new StringBuilder("a: &a [x,x,x,x,x,x,x,x,x,x]\n");
        for (int i = 0; i < 30; i++) {
            yaml.append("k").append(i).append(": *a\n");
        }

        ReviewConfig config = parser.parse(yaml.toString());

        assertFalse(config.warnings().isEmpty());
    }

    @Test
    void hugeFileIsRefused() {
        ReviewConfig config = parser.parse("exclude:\n" + "  - a\n".repeat(30_000));

        assertEquals(1, config.warnings().size());
        assertTrue(config.excludes().isEmpty());
    }
}
