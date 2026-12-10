package fr.reviewbot.infrastructure.out.llm;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Lit la réponse du modèle : une liste de remarques en JSON.
 *
 * <p>Un petit modèle se trompe souvent de format : texte avant ou après le JSON, balises ```json, virgule en trop,
 * réponse coupée au milieu parce qu'elle dépasse la longueur permise. Plutôt que de rejeter toute la réponse,
 * on récupère chaque objet {@code {...}} complet séparément et on ignore ceux qui sont abîmés. Les remarques déjà
 * complètes d'une réponse coupée sont donc conservées.
 */
final class LlmReplyParser {

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?");
    private static final Pattern DIGITS = Pattern.compile("\\d{1,6}");
    private static final Object MALFORMED = new Object();
    private static final Object NULL = new Object();

    private LlmReplyParser() {
    }

    /**
     * Une remarque du modèle, avant tout contrôle.
     *
     * @param line        numéro de ligne cité par le modèle, 0 s'il n'en cite pas
     * @param category    catégorie telle qu'écrite par le modèle ("" si absente)
     * @param severity    gravité telle qu'écrite par le modèle ("" si absente)
     * @param title       titre ("" si absent)
     * @param explanation explication ("" si absente)
     * @param suggestion  correction proposée ("" si absente)
     */
    record Remark(int line, String category, String severity, String title, String explanation, String suggestion) {
    }

    /** Les remarques lisibles de la réponse, dans l'ordre ; une réponse sans JSON utilisable donne une liste vide. */
    static List<Remark> parse(String reply) {
        List<Remark> remarks = new ArrayList<>();
        for (String candidate : objects(reply)) {
            Optional<Map<String, Object>> fields = new Json(candidate).object();
            if (fields.isPresent()) {
                remark(fields.get()).ifPresent(remarks::add);
            }
        }
        return remarks;
    }

    /** Tous les objets {...} complets du texte, le plus profond d'abord, en ignorant les accolades des chaînes. */
    private static List<String> objects(String text) {
        List<String> objects = new ArrayList<>();
        int begin = text.indexOf('{');
        if (begin < 0) {
            return objects;
        }
        Deque<Integer> starts = new ArrayDeque<>();
        boolean inString = false;
        boolean escaped = false;
        for (int i = begin; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                starts.push(i);
            } else if (c == '}' && !starts.isEmpty()) {
                objects.add(text.substring(starts.pop(), i + 1));
            }
        }
        return objects;
    }

    /** Une remarque est un objet qui donne une ligne et au moins un titre ou une explication. */
    private static Optional<Remark> remark(Map<String, Object> fields) {
        Optional<Object> line = first(fields, "ligne", "line");
        String title = text(fields, "titre", "title");
        String explanation = text(fields, "explication", "explanation", "message");
        if (line.isEmpty() || (title.isBlank() && explanation.isBlank())) {
            return Optional.empty();
        }
        return Optional.of(new Remark(lineNumber(line.get()), text(fields, "categorie", "category"),
                text(fields, "severite", "severity"), title, explanation, text(fields, "suggestion")));
    }

    private static Optional<Object> first(Map<String, Object> fields, String... names) {
        for (String name : names) {
            if (fields.containsKey(name)) {
                return Optional.of(fields.get(name));
            }
        }
        return Optional.empty();
    }

    private static String text(Map<String, Object> fields, String... names) {
        Optional<Object> value = first(fields, names);
        return value.isPresent() && value.get() instanceof String text ? text.trim() : "";
    }

    private static int lineNumber(Object value) {
        if (value instanceof Double number && number >= 0 && number < 1_000_000) {
            return number.intValue();
        }
        if (value instanceof String text && DIGITS.matcher(text.trim()).matches()) {
            return Integer.parseInt(text.trim());
        }
        return 0;
    }

    /**
     * Lecteur JSON minimal (objets, tableaux, chaînes, nombres, true, false, null) qui accepte une virgule en
     * trop avant une accolade ou un crochet fermant. Aucune exception : une erreur donne un résultat vide.
     */
    private static final class Json {

        private final String text;
        private int position;

        Json(String text) {
            this.text = text;
        }

        /** Lit tout le texte comme un objet ; vide si le texte n'est pas un objet JSON valide. */
        Optional<Map<String, Object>> object() {
            skipSpaces();
            Optional<Map<String, Object>> fields = readObject();
            skipSpaces();
            return position == text.length() ? fields : Optional.empty();
        }

        private Optional<Map<String, Object>> readObject() {
            if (!accept('{')) {
                return Optional.empty();
            }
            Map<String, Object> fields = new LinkedHashMap<>();
            skipSpaces();
            while (!accept('}')) {
                Object key = readString();
                skipSpaces();
                if (key == MALFORMED || !accept(':')) {
                    return Optional.empty();
                }
                Object value = readValue();
                if (value == MALFORMED) {
                    return Optional.empty();
                }
                fields.put((String) key, value);
                skipSpaces();
                if (!accept(',') && peek() != '}') {
                    return Optional.empty();
                }
                skipSpaces();
            }
            return Optional.of(fields);
        }

        private Object readValue() {
            skipSpaces();
            char c = peek();
            if (c == '{') {
                return readObject().<Object>map(fields -> fields).orElse(MALFORMED);
            }
            if (c == '[') {
                return readArray();
            }
            if (c == '"') {
                return readString();
            }
            if (text.startsWith("true", position)) {
                position += 4;
                return Boolean.TRUE;
            }
            if (text.startsWith("false", position)) {
                position += 5;
                return Boolean.FALSE;
            }
            if (text.startsWith("null", position)) {
                position += 4;
                return NULL;
            }
            return readNumber();
        }

        private Object readArray() {
            accept('[');
            List<Object> items = new ArrayList<>();
            skipSpaces();
            while (!accept(']')) {
                Object item = readValue();
                if (item == MALFORMED) {
                    return MALFORMED;
                }
                items.add(item);
                skipSpaces();
                if (!accept(',') && peek() != ']') {
                    return MALFORMED;
                }
                skipSpaces();
            }
            return items;
        }

        private Object readNumber() {
            int start = position;
            while (position < text.length() && "+-.eE0123456789".indexOf(text.charAt(position)) >= 0) {
                position++;
            }
            String number = text.substring(start, position);
            return NUMBER.matcher(number).matches() ? (Object) Double.valueOf(number) : MALFORMED;
        }

        private Object readString() {
            if (!accept('"')) {
                return MALFORMED;
            }
            StringBuilder out = new StringBuilder();
            while (position < text.length()) {
                char c = text.charAt(position++);
                if (c == '"') {
                    return out.toString();
                }
                if (c != '\\') {
                    out.append(c);
                } else if (!readEscape(out)) {
                    return MALFORMED;
                }
            }
            return MALFORMED;
        }

        /** Lit la suite d'un antislash ; faux si la séquence est invalide. */
        private boolean readEscape(StringBuilder out) {
            if (position >= text.length()) {
                return false;
            }
            char c = text.charAt(position++);
            switch (c) {
                case '"', '\\', '/' -> out.append(c);
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    int code = 0;
                    if (position + 4 > text.length()) {
                        return false;
                    }
                    for (int i = 0; i < 4; i++) {
                        int digit = Character.digit(text.charAt(position++), 16);
                        if (digit < 0) {
                            return false;
                        }
                        code = code * 16 + digit;
                    }
                    out.append((char) code);
                }
                default -> {
                    return false;
                }
            }
            return true;
        }

        private boolean accept(char expected) {
            if (peek() == expected) {
                position++;
                return true;
            }
            return false;
        }

        /** Le caractère courant, ou le caractère nul à la fin du texte. */
        private char peek() {
            return position < text.length() ? text.charAt(position) : '\0';
        }

        private void skipSpaces() {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
        }
    }
}
