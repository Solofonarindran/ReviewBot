package fr.reviewbot.infrastructure.out.llm;


import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** Retrouve le fichier du modèle (.gguf) : soit le chemin donné, soit le premier .gguf d'un dossier. */
final class ModelLocator {

    private ModelLocator() {
    }

    /**
     * @param location un fichier .gguf, ou un dossier qui en contient
     * @return le fichier du modèle ; si le dossier en contient plusieurs, le premier par ordre alphabétique
     * @throws IOException si le chemin n'existe pas ou si le dossier ne contient aucun .gguf
     */
    static Path locate(Path location) throws IOException {
        if (Files.isRegularFile(location)) {
            return location;
        }
        if (!Files.isDirectory(location)) {
            throw new IOException("Modèle introuvable : " + location);
        }
        try (Stream<Path> files = Files.list(location)) {
            return files
                    .filter(file -> file.getFileName().toString().endsWith(".gguf"))
                    .sorted()
                    .findFirst()
                    .orElseThrow(() -> new IOException("Aucun fichier .gguf dans " + location));
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }
}