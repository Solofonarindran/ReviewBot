package fr.reviewbot.domain.model;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReviewConfigTest {

    @Test
    void defaultsEnableEveryTool() {
        ReviewConfig config = ReviewConfig.defaults();

        for (ModalEnum.Tool tool : ModalEnum.Tool.values()) {
            assertTrue(config.isEnabled(tool));
        }
        assertTrue(config.excludes().isEmpty());
        assertTrue(config.warnings().isEmpty());
    }

    @Test
    void defaultsWithWarningKeepsTheWarning() {
        assertEquals(List.of("oups"), ReviewConfig.defaultsWithWarning("oups").warnings());
    }

    @Test
    void aDisabledToolIsNotEnabled() {
        var tools = EnumSet.allOf(ModalEnum.Tool.class);
        tools.remove(ModalEnum.Tool.PMD);

        ReviewConfig config = new ReviewConfig(tools, List.of(), List.of());

        assertFalse(config.isEnabled(ModalEnum.Tool.PMD));
        assertTrue(config.isEnabled(ModalEnum.Tool.CHECKSTYLE));
    }

    @Test
    void noToolsAtAllIsAllowed() {
        ReviewConfig config = new ReviewConfig(EnumSet.noneOf(ModalEnum.Tool.class), List.of(), List.of());

        assertFalse(config.isEnabled(ModalEnum.Tool.CHECKSTYLE));
    }

    @Test
    void globsExcludeFiles() {
        ReviewConfig config = new ReviewConfig(EnumSet.allOf(ModalEnum.Tool.class),
                List.of("**/generated/**", "src/test/**"), List.of());

        assertTrue(config.isExcluded("src/main/java/generated/A.java"));
        assertTrue(config.isExcluded("src/test/java/ATest.java"));
        assertFalse(config.isExcluded("src/main/java/A.java"));
    }

    @Test
    void noExcludeMeansNothingIsExcluded() {
        assertFalse(ReviewConfig.defaults().isExcluded("A.java"));
    }

    @Test
    void snapshotIsJsonWithToolsExcludesAndWarnings() {
        var tools = EnumSet.of(ModalEnum.Tool.CHECKSTYLE, ModalEnum.Tool.PMD);
        ReviewConfig config = new ReviewConfig(tools, List.of("a/**"), List.of("dit \"x\"\n"));

        assertEquals("{\"tools\":[\"CHECKSTYLE\",\"PMD\"],\"exclude\":[\"a/**\"],"
                + "\"warnings\":[\"dit \\\"x\\\"\\n\"]}", config.toSnapshot());
    }

    @Test
    void snapshotEscapesBackslashesAndControlCharacters() {
        ReviewConfig config = new ReviewConfig(EnumSet.noneOf(ModalEnum.Tool.class), List.of("a\\b\u0001"), List.of());

        assertEquals("{\"tools\":[],\"exclude\":[\"a\\\\b\\u0001\"],\"warnings\":[]}", config.toSnapshot());
    }
}
