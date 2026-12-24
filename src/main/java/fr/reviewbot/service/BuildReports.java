package fr.reviewbot.service;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Lecture des rapports écrits par Maven dans le dossier du projet : Surefire (tests) et JaCoCo (couverture).
 *
 * <p>Ces fichiers viennent d'un code qui n'est pas de confiance : on ne suit aucun lien symbolique, la taille de
 * chaque fichier est bornée, et l'analyse XML ignore les DTD et les entités externes.
 */
public final class BuildReports {

    private static final long MAX_FILE_BYTES = 8L << 20;
    private static final int MAX_FILES = 2000;
    private static final int MAX_DEPTH = 8;
    private static final int MAX_DETAILS = 4000;

    private BuildReports() {
    }

    /** Un test en échec ou en erreur. */
    public record TestFailure(String className, String testName, String type, String message, String details) {

        public TestFailure {
            Objects.requireNonNull(className, "className");
            Objects.requireNonNull(testName, "testName");
            type = type == null ? "" : type;
            message = message == null ? "" : message;
            details = details == null ? "" : details;
        }
    }

    /** Résultat des tests : nombre de tests exécutés (hors ignorés) et liste des échecs. */
    public record TestReport(int executed, List<TestFailure> failures) {

        public TestReport {
            if (executed < 0) {
                throw new IllegalArgumentException("executed ne peut pas être négatif");
            }
            failures = List.copyOf(failures);
        }
    }

    /**
     * Couverture d'un fichier source.
     *
     * @param sourcePath dossier du package et nom du fichier, par exemple {@code fr/reviewbot/A.java}
     * @param uncovered  lignes exécutables jamais exécutées
     * @param covered    lignes exécutables au moins partiellement exécutées
     */
    public record FileCoverage(String sourcePath, Set<Integer> uncovered, Set<Integer> covered) {

        public FileCoverage {
            Objects.requireNonNull(sourcePath, "sourcePath");
            uncovered = Set.copyOf(uncovered);
            covered = Set.copyOf(covered);
        }

        /** Vrai si la ligne est exécutable (elle figure dans le rapport). */
        public boolean isExecutable(int line) {
            return uncovered.contains(line) || covered.contains(line);
        }
    }

    /** Couverture par fichier, clé = {@link FileCoverage#sourcePath()}. */
    public record CoverageReport(Map<String, FileCoverage> files) {

        public CoverageReport {
            files = Map.copyOf(files);
        }

        /** Le fichier dont le chemin dans le dépôt se termine par la clé du rapport. */
        public Optional<FileCoverage> forFile(String repositoryPath) {
            return files.values().stream()
                    .filter(f -> repositoryPath.equals(f.sourcePath()) || repositoryPath.endsWith("/" + f.sourcePath()))
                    .findFirst();
        }
    }

    /**
     * Lit les rapports Surefire de tous les modules du projet.
     *
     * @return vide si aucun rapport n'a été produit
     * @throws IOException si le dossier ne peut pas être parcouru
     */
    public static Optional<TestReport> readTests(Path root) throws IOException {
        var reports = find(root, name -> name.startsWith("TEST-") && name.endsWith(".xml"), "surefire-reports");
        if (reports.isEmpty()) {
            return Optional.empty();
        }
        int executed = 0;
        List<TestFailure> failures = new ArrayList<>();
        for (Path report : reports) {
            var counts = new int[1];
            try (InputStream in = Files.newInputStream(report)) {
                failures.addAll(parseTests(in, counts));
            } catch (XMLStreamException e) {
                throw new IOException("Rapport Surefire illisible : " + report.getFileName(), e);
            }
            executed += counts[0];
        }
        return Optional.of(new TestReport(executed, failures));
    }

    /**
     * Lit les rapports JaCoCo (XML) de tous les modules du projet.
     *
     * @return vide si aucun rapport n'a été produit
     * @throws IOException si le dossier ne peut pas être parcouru
     */
    public static Optional<CoverageReport> readCoverage(Path root) throws IOException {
        var reports = find(root, name -> name.equals("jacoco.xml"), "jacoco");
        if (reports.isEmpty()) {
            return Optional.empty();
        }
        Map<String, FileCoverage> files = new HashMap<>();
        for (Path report : reports) {
            try (InputStream in = Files.newInputStream(report)) {
                parseCoverage(in).forEach(f -> files.merge(f.sourcePath(), f, BuildReports::merge));
            } catch (XMLStreamException e) {
                throw new IOException("Rapport JaCoCo illisible : " + report.getFileName(), e);
            }
        }
        return Optional.of(new CoverageReport(files));
    }

    /**
     * Un défaut trouvé par SpotBugs.
     *
     * @param sourcePath chemin relatif au package, par exemple {@code fr/reviewbot/A.java}
     * @param priority   1 (haute), 2 (moyenne) ou 3 (basse)
     */
    public record Bug(String type, int priority, String category, String sourcePath, int line, String message) {

        public Bug {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(category, "category");
            Objects.requireNonNull(sourcePath, "sourcePath");
            Objects.requireNonNull(message, "message");
        }

        /** Vrai si ce défaut est dans le fichier du dépôt donné (le chemin du rapport en est la fin). */
        public boolean isIn(String repositoryPath) {
            return repositoryPath.equals(sourcePath) || repositoryPath.endsWith("/" + sourcePath);
        }
    }

    /** Une remarque du compilateur (Error Prone) : fichier, ligne, erreur ou avertissement, règle et message. */
    public record CompilerWarning(String path, int line, boolean error, String rule, String message) {

        public CompilerWarning {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(rule, "rule");
            Objects.requireNonNull(message, "message");
        }
    }

    private static final Pattern JAVAC_LINE =
            Pattern.compile("^(\\S[^:\\n]*\\.java):(\\d+): (warning|error): \\[(\\w+)] (.*)$", Pattern.MULTILINE);

    /**
     * Lit le rapport XML de SpotBugs ({@code target/spotbugsXml.xml}).
     *
     * @return vide si le rapport n'existe pas
     * @throws IOException si le dossier ne peut pas être parcouru ou si le rapport est illisible
     */
    public static Optional<List<Bug>> readBugs(Path root) throws IOException {
        var reports = find(root, name -> name.equals("spotbugsXml.xml"), "target");
        if (reports.isEmpty()) {
            return Optional.empty();
        }
        List<Bug> bugs = new ArrayList<>();
        for (Path report : reports) {
            try (InputStream in = Files.newInputStream(report)) {
                bugs.addAll(parseBugs(in));
            } catch (XMLStreamException e) {
                throw new IOException("Rapport SpotBugs illisible : " + report.getFileName(), e);
            }
        }
        return Optional.of(bugs);
    }

    static List<Bug> parseBugs(InputStream in) throws XMLStreamException {
        XMLStreamReader xml = reader(in);
        List<Bug> bugs = new ArrayList<>();
        int depth = 0;
        int bugDepth = -1;
        String type = "";
        String category = "";
        int priority = 3;
        String message = "";
        String sourcePath = "";
        int line = 0;
        boolean inMessage = false;
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                depth++;
                String name = xml.getLocalName();
                if (name.equals("BugInstance")) {
                    bugDepth = depth;
                    type = attribute(xml, "type");
                    category = attribute(xml, "category");
                    priority = number(attribute(xml, "priority"));
                    message = "";
                    sourcePath = "";
                    line = 0;
                } else if (bugDepth > 0 && depth == bugDepth + 1 && name.equals("LongMessage")) {
                    inMessage = true;
                } else if (bugDepth > 0 && depth == bugDepth + 1 && name.equals("SourceLine")
                        && attribute(xml, "primary").equals("true")) {
                    sourcePath = attribute(xml, "sourcepath");
                    line = number(attribute(xml, "start"));
                }
            } else if (event == XMLStreamConstants.CHARACTERS && inMessage) {
                message = message + xml.getText();
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                String name = xml.getLocalName();
                inMessage = false;
                if (name.equals("BugInstance") && depth == bugDepth) {
                    if (!sourcePath.isEmpty() && line > 0) {
                        bugs.add(new Bug(type, priority, category, sourcePath, line, message.strip()));
                    }
                    bugDepth = -1;
                }
                depth--;
            }
        }
        xml.close();
        return bugs;
    }

    /** Extrait les remarques d'Error Prone de la sortie de {@code javac} ({@code A.java:12: warning: [Règle] texte}). */
    public static List<CompilerWarning> parseJavac(String output) {
        List<CompilerWarning> found = new ArrayList<>();
        var matcher = JAVAC_LINE.matcher(output);
        while (matcher.find()) {
            found.add(new CompilerWarning(matcher.group(1), Integer.parseInt(matcher.group(2)),
                    matcher.group(3).equals("error"), matcher.group(4), matcher.group(5).strip()));
        }
        return found;
    }

    static List<TestFailure> parseTests(InputStream in, int[] executed) throws XMLStreamException {
        XMLStreamReader xml = reader(in);
        List<TestFailure> failures = new ArrayList<>();
        String className = "";
        String testName = "";
        boolean skipped = false;
        boolean failed = false;
        String type = "";
        String message = "";
        StringBuilder details = null;
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (xml.getLocalName()) {
                    case "testcase" -> {
                        className = attribute(xml, "classname");
                        testName = attribute(xml, "name");
                        skipped = false;
                        failed = false;
                    }
                    case "skipped" -> skipped = true;
                    case "failure", "error" -> {
                        failed = true;
                        type = attribute(xml, "type");
                        message = attribute(xml, "message");
                        details = new StringBuilder();
                    }
                    default -> {
                    }
                }
            } else if ((event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA)
                    && details != null && details.length() < MAX_DETAILS) {
                details.append(xml.getText());
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                String name = xml.getLocalName();
                if (name.equals("failure") || name.equals("error")) {
                    failures.add(new TestFailure(className, testName, type, message, cut(details.toString())));
                    details = null;
                } else if (name.equals("testcase") && !skipped) {
                    executed[0]++;
                }
            }
        }
        xml.close();
        return failures;
    }

    static List<FileCoverage> parseCoverage(InputStream in) throws XMLStreamException {
        XMLStreamReader xml = reader(in);
        List<FileCoverage> files = new ArrayList<>();
        String packageName = "";
        String file = "";
        Set<Integer> uncovered = new TreeSet<>();
        Set<Integer> covered = new TreeSet<>();
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (xml.getLocalName()) {
                    case "package" -> packageName = attribute(xml, "name");
                    case "sourcefile" -> {
                        file = attribute(xml, "name");
                        uncovered = new TreeSet<>();
                        covered = new TreeSet<>();
                    }
                    case "line" -> {
                        int number = number(attribute(xml, "nr"));
                        if (number > 0 && !file.isEmpty()) {
                            boolean noInstructionCovered = number(attribute(xml, "ci")) == 0;
                            boolean someMissed = number(attribute(xml, "mi")) > 0;
                            if (noInstructionCovered && someMissed) {
                                uncovered.add(number);
                            } else {
                                covered.add(number);
                            }
                        }
                    }
                    default -> {
                    }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals("sourcefile")) {
                String path = packageName.isEmpty() ? file : packageName + "/" + file;
                files.add(new FileCoverage(path, uncovered, covered));
                file = "";
            }
        }
        xml.close();
        return files;
    }

    private static FileCoverage merge(FileCoverage a, FileCoverage b) {
        Set<Integer> covered = new TreeSet<>(a.covered());
        covered.addAll(b.covered());
        Set<Integer> uncovered = new TreeSet<>(a.uncovered());
        uncovered.addAll(b.uncovered());
        uncovered.removeAll(covered);
        return new FileCoverage(a.sourcePath(), uncovered, covered);
    }

    private static XMLStreamReader reader(InputStream in) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        return factory.createXMLStreamReader(in);
    }

    private static String attribute(XMLStreamReader xml, String name) {
        String value = xml.getAttributeValue(null, name);
        return value == null ? "" : value;
    }

    private static int number(String text) {
        try {
            return Integer.parseInt(text.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String cut(String text) {
        String stripped = text.strip();
        return stripped.length() <= MAX_DETAILS ? stripped : stripped.substring(0, MAX_DETAILS);
    }

    /** Fichiers réguliers (jamais un lien) portant ce nom, dans un dossier de ce nom, sous {@code target/}. */
    static List<Path> find(Path root, Predicate<String> fileName, String directoryName) throws IOException {
        try (Stream<Path> paths = Files.walk(root, MAX_DEPTH)) {
            return paths
                    .filter(file -> file.getFileName() != null && fileName.test(file.getFileName().toString()))
                    .filter(file -> file.getParent().getFileName().toString().equals(directoryName))
                    .filter(file -> isUnderTarget(root, file))
                    .filter(BuildReports::isSmallRegularFile)
                    .limit(MAX_FILES)
                    .toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private static boolean isSmallRegularFile(Path file) {
        try {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return attributes.isRegularFile() && attributes.size() <= MAX_FILE_BYTES;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isUnderTarget(Path root, Path file) {
        for (Path part : root.relativize(file)) {
            if (part.toString().equals("target")) {
                return true;
            }
        }
        return false;
    }
}