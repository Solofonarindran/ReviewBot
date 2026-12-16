package fr.reviewbot.infrastructure.out;

import fr.reviewbot.domain.model.ModalEnum;

import fr.reviewbot.application.port.out.CodeChecker;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.sourceforge.pmd.PMDConfiguration;
import net.sourceforge.pmd.PmdAnalysis;
import net.sourceforge.pmd.reporting.Report;
import net.sourceforge.pmd.reporting.RuleViolation;

/** PMD appelé directement comme bibliothèque, avec le jeu de règles « quickstart ». Il ne fait que lire le code. */
public final class PmdChecker implements CodeChecker {

    static final String RULESET = "rulesets/java/quickstart.xml";

    @Override
    public ModalEnum.Tool tool() {
        return ModalEnum.Tool.PMD;
    }

    @Override
    public List<Violation> check(Path root, List<String> paths) {
        Path base = root.toAbsolutePath().normalize();
        var configuration = new PMDConfiguration();
        configuration.setThreads(1);
        configuration.addRuleSet(RULESET);
        paths.forEach(p -> configuration.addInputPath(base.resolve(p)));
        List<Violation> violations = new ArrayList<>();
        try (PmdAnalysis analysis = PmdAnalysis.create(configuration)) {
            Report report = analysis.performAnalysisAndCollectReport();
            for (RuleViolation v : report.getViolations()) {
                Path file = Path.of(v.getFileId().getAbsolutePath()).toAbsolutePath().normalize();
                violations.add(new Violation(base.relativize(file).toString().replace(File.separatorChar, '/'),
                        v.getBeginLine(), v.getRule().getName(), v.getDescription(),
                        severityOf(v.getRule().getPriority().getPriority()),
                        categoryOf(v.getRule().getRuleSetName())));
            }
        }
        return violations;
    }

    /** Priorité PMD : 1 et 2 sont les plus graves, 3 est moyenne, 4 et 5 sont des informations. */
    static ModalEnum.Severity severityOf(int priority) {
        if (priority <= 2) {
            return ModalEnum.Severity.MAJOR;
        }
        return priority == 3 ? ModalEnum.Severity.MINOR : ModalEnum.Severity.INFO;
    }

    /** Les noms de jeux de règles de PMD : « Error Prone », « Security », « Code Style », « Documentation »... */
    static ModalEnum.Category categoryOf(String ruleSetName) {
        return switch (ruleSetName) {
            case "Error Prone", "Multithreading" -> ModalEnum.Category.BUG;
            case "Security" -> ModalEnum.Category.SECURITY;
            case "Code Style" -> ModalEnum.Category.STYLE;
            case "Documentation" -> ModalEnum.Category.DOC;
            default -> ModalEnum.Category.CODE;
        };
    }
}
