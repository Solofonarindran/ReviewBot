package fr.reviewbot.infrastructure.out;

import fr.reviewbot.domain.model.ModalEnum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.puppycrawl.tools.checkstyle.api.SeverityLevel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import fr.reviewbot.domain.model.ModalEnum;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Le vrai Checkstyle sur un petit fichier : un import jamais utilisé. */
class CheckstyleCheckerTest {

    @TempDir
    Path folder;

    @Test
    void reportsAnUnusedImportWithItsLine() throws IOException {
        Files.createDirectories(folder.resolve("src"));
        Files.writeString(folder.resolve("src/A.java"), """
                package demo;

                import java.util.List;

                class A {
                }
                """);

        var violations = new CheckstyleChecker().check(folder, List.of("src/A.java"));

        var unused = violations.stream().filter(v -> v.ruleId().equals("UnusedImports")).findFirst().orElseThrow();
        assertEquals("src/A.java", unused.path());
        assertEquals(3, unused.line());
        assertEquals(ModalEnum.Severity.MINOR, unused.severity());
        assertEquals(ModalEnum.Category.STYLE, unused.category());
    }

    @Test
    void aCleanFileHasNoViolation() throws IOException {
        Files.writeString(folder.resolve("B.java"), "package demo;\n\nclass B {\n}\n");

        assertTrue(new CheckstyleChecker().check(folder, List.of("B.java")).isEmpty());
    }

    @Test
    void isTheCheckstyleTool() {
        assertEquals(ModalEnum.Tool.CHECKSTYLE, new CheckstyleChecker().tool());
    }

    @Test
    void mapsSeverityCategoryAndRuleNames() {
        assertEquals(ModalEnum.Severity.MAJOR, CheckstyleChecker.severityOf(SeverityLevel.ERROR));
        assertEquals(ModalEnum.Severity.MINOR, CheckstyleChecker.severityOf(SeverityLevel.WARNING));
        assertEquals(ModalEnum.Severity.INFO, CheckstyleChecker.severityOf(SeverityLevel.INFO));
        assertEquals(ModalEnum.Severity.INFO, CheckstyleChecker.severityOf(SeverityLevel.IGNORE));
        assertEquals(ModalEnum.Category.DOC, CheckstyleChecker.categoryOf("com.x.checks.javadoc.MissingJavadocMethodCheck"));
        assertEquals(ModalEnum.Category.CODE, CheckstyleChecker.categoryOf("com.x.checks.coding.EqualsHashCodeCheck"));
        assertEquals(ModalEnum.Category.STYLE, CheckstyleChecker.categoryOf("com.x.checks.imports.UnusedImportsCheck"));
        assertEquals("UnusedImports", CheckstyleChecker.ruleOf("com.x.checks.imports.UnusedImportsCheck"));
        assertEquals("Autre", CheckstyleChecker.ruleOf("Autre"));
    }
}
