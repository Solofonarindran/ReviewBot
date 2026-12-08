package fr.reviewbot.domain.model;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * La configuration d'une revue, lue dans le fichier {@code .reviewbot.yml} du dépôt (ou celle par défaut).
 *
 * @param enabledTools outils à lancer
 * @param excludes     motifs glob des fichiers à ne pas analyser, par exemple {@code **}{@code /generated/**}
 * @param warnings     remarques sur le fichier de configuration (clé inconnue, valeur invalide...)
 */
public record ReviewConfig(Set<ModalEnum.Tool> enabledTools, List<String> excludes, List<String> warnings) {

    public ReviewConfig {
        enabledTools = enabledTools.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(enabledTools));
        excludes = List.copyOf(excludes);
        warnings = List.copyOf(warnings);
    }

    /** Tous les outils, aucune exclusion. */
    public static ReviewConfig defaults() {
        return new ReviewConfig(EnumSet.allOf(ModalEnum.Tool.class), List.of(), List.of());
    }

    /** La configuration par défaut, avec une remarque expliquant pourquoi. */
    public static ReviewConfig defaultsWithWarning(String warning) {
        return new ReviewConfig(EnumSet.allOf(ModalEnum.Tool.class), List.of(), List.of(warning));
    }

    public boolean isEnabled(ModalEnum.Tool tool) {
        return enabledTools.contains(tool);
    }

    /** Vrai si le fichier (chemin relatif à la racine du dépôt, séparateur "/") est exclu de l'analyse. */
    public boolean isExcluded(String path) {
        for (String pattern : excludes) {
            PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
            if (matcher.matches(Path.of(path)) || matcher.matches(Path.of("/" + path))) {
                return true;
            }
        }
        return false;
    }

    /** Copie en JSON, à garder avec la revue pour savoir plus tard avec quelle configuration elle a été faite. */
    public String toSnapshot() {
        List<String> tools = new ArrayList<>();
        EnumSet.allOf(ModalEnum.Tool.class).stream().filter(enabledTools::contains).forEach(t -> tools.add(quote(t.name())));
        return "{\"tools\":" + array(tools)
                + ",\"exclude\":" + array(excludes.stream().map(ReviewConfig::quote).toList())
                + ",\"warnings\":" + array(warnings.stream().map(ReviewConfig::quote).toList()) + "}";
    }

    private static String array(List<String> jsonValues) {
        return "[" + String.join(",", jsonValues) + "]";
    }

    private static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}

