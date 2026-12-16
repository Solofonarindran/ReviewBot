package fr.reviewbot.infrastructure.out;

import fr.reviewbot.domain.model.ModalEnum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Le vrai PMD sur un petit fichier : un import jamais utilisé et un bloc catch vide. */
class PmdCheckerTest {

    @TempDir
    Path folder;

    @Test
    void reportsViolationsWithRelativePathAndLine() throws IOException {
        Files.createDirectories(folder.resolve("src"));
        Files.writeString(folder.resolve("src/A.java"), """
                package demo;

                import java.util.List;

                class A {
                    void run() {
                        try {
                            Thread.sleep(1);
                        } catch (InterruptedException e) {
                        }
                    }
                }
                """);

        var violations = new PmdChecker().check(folder, List.of("src/A.java"));

        assertFalse(violations.isEmpty());
        assertEquals("src/A.java", violations.get(0).path());
        assertFalse(violations.stream().anyMatch(v -> v.line() <= 0));
    }

    @Test
    void isThePmdTool() {
        assertEquals(ModalEnum.Tool.PMD, new PmdChecker().tool());
    }

    @Test
    void mapsPriorityAndRuleSetNames() {
        assertEquals(ModalEnum.Severity.MAJOR, PmdChecker.severityOf(1));
        assertEquals(ModalEnum.Severity.MAJOR, PmdChecker.severityOf(2));
        assertEquals(ModalEnum.Severity.MINOR, PmdChecker.severityOf(3));
        assertEquals(ModalEnum.Severity.INFO, PmdChecker.severityOf(4));
        assertEquals(ModalEnum.Severity.INFO, PmdChecker.severityOf(5));
        assertEquals(ModalEnum.Category.BUG, PmdChecker.categoryOf("Error Prone"));
        assertEquals(ModalEnum.Category.BUG, PmdChecker.categoryOf("Multithreading"));
        assertEquals(ModalEnum.Category.SECURITY, PmdChecker.categoryOf("Security"));
        assertEquals(ModalEnum.Category.STYLE, PmdChecker.categoryOf("Code Style"));
        assertEquals(ModalEnum.Category.DOC, PmdChecker.categoryOf("Documentation"));
        assertEquals(ModalEnum.Category.CODE, PmdChecker.categoryOf("Design"));
    }
}

