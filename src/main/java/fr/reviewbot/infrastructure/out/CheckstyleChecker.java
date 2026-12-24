package fr.reviewbot.infrastructure.out;

import com.puppycrawl.tools.checkstyle.Checker;
import com.puppycrawl.tools.checkstyle.ConfigurationLoader;
import com.puppycrawl.tools.checkstyle.PropertiesExpander;
import com.puppycrawl.tools.checkstyle.api.CheckstyleException;
import com.puppycrawl.tools.checkstyle.api.Configuration;
import fr.reviewbot.application.port.out.CodeChecker;
import fr.reviewbot.domain.model.ModalEnum;
import com.puppycrawl.tools.checkstyle.api.AuditEvent;
import com.puppycrawl.tools.checkstyle.api.AuditListener;
import com.puppycrawl.tools.checkstyle.api.SeverityLevel;
import org.xml.sax.InputSource;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Checkstyle appelé directement comme bibliothèque, avec les règles de {@code reviewbot-checkstyle.xml}.
 * Il lit les fichiers sans exécuter leur code.
 */
public final class CheckstyleChecker implements CodeChecker {

    static final String CONFIGURATION = "/reviewbot-checkstyle.xml";
    static final String JAVADOC_CONFIGURATION = "/reviewbot-javadoc.xml";

    private final ModalEnum.Tool tool;
    private final String configuration;

    /** Les règles de style et de code, présentées comme l'outil CHECKSTYLE. */
    public CheckstyleChecker() {
        this(ModalEnum.Tool.CHECKSTYLE, CONFIGURATION);
    }

    private CheckstyleChecker(ModalEnum.Tool tool, String configuration) {
        this.tool = tool;
        this.configuration = configuration;
    }

    /** Les règles de documentation (javadoc), présentées comme l'outil JAVADOC. */
    public static CheckstyleChecker javadoc() {
        return new CheckstyleChecker(ModalEnum.Tool.JAVADOC, JAVADOC_CONFIGURATION);
    }

    @Override
    public ModalEnum.Tool tool() {
        return tool;
    }

    /**
     * @throws IOException si la configuration est introuvable ou invalide, ou si Checkstyle échoue
     */
    @Override
    public List<Violation> check(Path root, List<String> paths) throws IOException {
        Configuration loaded = loadConfiguration(configuration);
        var collector = new Collector(root);
        var checker = new Checker();
        try {
            checker.setModuleClassLoader(Checker.class.getClassLoader());
            checker.configure(loaded);
            checker.addListener(collector);
            checker.process(paths.stream().map(p -> root.resolve(p).toFile()).toList());
        } catch (CheckstyleException e) {
            throw new IOException("Checkstyle a échoué : " + e.getMessage(), e);
        } finally {
            checker.destroy();
        }
        return collector.violations;
    }

    private static Configuration loadConfiguration(String resource) throws IOException {
        try (InputStream in = CheckstyleChecker.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("Configuration Checkstyle introuvable : " + resource);
            }
            return ConfigurationLoader.loadConfiguration(new InputSource(in),
                    new PropertiesExpander(new Properties()), ConfigurationLoader.IgnoredModulesOptions.EXECUTE);
        } catch (CheckstyleException e) {
            throw new IOException("Configuration Checkstyle invalide : " + e.getMessage(), e);
        }
    }

    static ModalEnum.Severity severityOf(SeverityLevel level) {
        return switch (level) {
            case ERROR -> ModalEnum.Severity.MAJOR;
            case WARNING -> ModalEnum.Severity.MINOR;
            case INFO, IGNORE -> ModalEnum.Severity.INFO;
        };
    }

    /** Les règles de javadoc sont de la documentation, celles de "coding" du code, le reste du style. */
    static ModalEnum.Category categoryOf(String sourceName) {
        if (sourceName.contains(".javadoc.")) {
            return ModalEnum.Category.DOC;
        }
        return sourceName.contains(".coding.") ? ModalEnum.Category.CODE : ModalEnum.Category.STYLE;
    }

    /** "com...checks.imports.UnusedImportsCheck" devient "UnusedImports". */
    static String ruleOf(String sourceName) {
        String simple = sourceName.substring(sourceName.lastIndexOf('.') + 1);
        return simple.endsWith("Check") ? simple.substring(0, simple.length() - "Check".length()) : simple;
    }

    /** Écoute Checkstyle et garde les violations. */
    private static final class Collector implements AuditListener {

        final List<Violation> violations = new ArrayList<>();
        private final Path root;

        Collector(Path root) {
            this.root = root.toAbsolutePath().normalize();
        }

        @Override
        public void addError(AuditEvent event) {
            Path file = Path.of(event.getFileName()).toAbsolutePath().normalize();
            String relative = root.relativize(file).toString().replace(File.separatorChar, '/');
            String source = event.getSourceName() == null ? "" : event.getSourceName();
            violations.add(new Violation(relative, event.getLine(), ruleOf(source), event.getMessage(),
                    severityOf(event.getSeverityLevel()), categoryOf(source)));
        }

        @Override
        public void addException(AuditEvent event, Throwable throwable) {
            // Une erreur interne sur un fichier (par exemple une syntaxe non reconnue) n'est pas une remarque de code.
        }

        @Override
        public void auditStarted(AuditEvent event) {
        }

        @Override
        public void auditFinished(AuditEvent event) {
        }

        @Override
        public void fileStarted(AuditEvent event) {
        }

        @Override
        public void fileFinished(AuditEvent event) {
        }
    }
}
