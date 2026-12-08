package fr.reviewbot.infrastructure.out;

import fr.reviewbot.application.port.out.ReviewConfigParser;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.ReviewConfig;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.nio.file.FileSystems;
import java.util.*;
import java.util.regex.PatternSyntaxException;

/**
 * Lit {@code .reviewbot.yml} :
 * <pre>
 * tools:
 *   checkstyle: true
 *   spotbugs: false
 * exclude:
 *   - "**&#47;generated/**"
 * </pre>
 * Un outil non cité reste actif. Tout ce qui est invalide donne une remarque, jamais une erreur : un fichier
 * de configuration cassé ne doit pas empêcher la revue.
 */
public final class SnakeYamlReviewConfigParser implements ReviewConfigParser {

    private static final int MAX_CHARS = 100_000;

    @Override
    public ReviewConfig parse(String yaml) {
        if (yaml == null || yaml.isBlank()) {
            return ReviewConfig.defaults();
        }
        if (yaml.length() > MAX_CHARS) {
            return ReviewConfig.defaultsWithWarning(".reviewbot.yml trop long : configuration par défaut utilisée");
        }
        Object root;
        try {
            root = newYaml().load(yaml);
        } catch (YAMLException e) {
            // Contenu fourni par l'utilisateur : un YAML invalide est une erreur attendue, pas un bug.
            return ReviewConfig.defaultsWithWarning(".reviewbot.yml illisible : configuration par défaut utilisée");
        }
        if (root == null) {
            return ReviewConfig.defaults();
        }
        if (!(root instanceof Map<?, ?> map)) {
            return ReviewConfig.defaultsWithWarning(
                    ".reviewbot.yml doit contenir des clés (tools, exclude) : configuration par défaut utilisée");
        }
        List<String> warnings = new ArrayList<>();
        Set<ModalEnum.Tool> tools = readTools(map.get("tools"), warnings);
        List<String> excludes = readExcludes(map.get("exclude"), warnings);
        map.keySet().stream()
                .map(String::valueOf)
                .filter(key -> !key.equals("tools") && !key.equals("exclude"))
                .forEach(key -> warnings.add("Clé inconnue ignorée : " + key));
        return new ReviewConfig(tools, excludes, warnings);
    }

    private static Yaml newYaml() {
        var options = new LoaderOptions();
        options.setMaxAliasesForCollections(10);
        options.setCodePointLimit(MAX_CHARS);
        options.setAllowDuplicateKeys(false);
        return new Yaml(new SafeConstructor(options));
    }

    private static Set<ModalEnum.Tool> readTools(Object value, List<String> warnings) {
        Set<ModalEnum.Tool> tools = EnumSet.allOf(ModalEnum.Tool.class);
        if (value == null) {
            return tools;
        }
        if (!(value instanceof Map<?, ?> map)) {
            warnings.add("'tools' doit être une table nom: true/false : ignoré");
            return tools;
        }
        map.forEach((key, enabled) -> {
            String name = String.valueOf(key);
            var tool = toolNamed(name);
            if (tool.isEmpty()) {
                warnings.add("Outil inconnu ignoré : " + name);
            } else if (!(enabled instanceof Boolean flag)) {
                warnings.add("Valeur invalide pour l'outil " + name + " (true ou false attendu) : ignorée");
            } else if (!flag) {
                tools.remove(tool.get());
            }
        });
        return tools;
    }

    private static Optional<ModalEnum.Tool> toolNamed(String name) {
        String wanted = name.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(ModalEnum.Tool.values()).filter(tool -> tool.name().equals(wanted)).findFirst();
    }

    private static List<String> readExcludes(Object value, List<String> warnings) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            warnings.add("'exclude' doit être une liste de motifs : ignoré");
            return List.of();
        }
        List<String> patterns = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof String pattern && !pattern.isBlank() && isValidGlob(pattern.trim())) {
                patterns.add(pattern.trim());
            } else {
                warnings.add("Motif d'exclusion invalide ignoré : " + item);
            }
        }
        return patterns;
    }

    /** Vrai si le motif est un glob valide (un motif écrit par l'utilisateur peut être mal formé, par exemple "[a"). */
    private static boolean isValidGlob(String pattern) {
        try {
            FileSystems.getDefault().getPathMatcher("glob:" + pattern);
            return true;
        } catch (PatternSyntaxException e) {
            return false;
        }
    }
}

