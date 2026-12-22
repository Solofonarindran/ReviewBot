package fr.reviewbot.application.port.out;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;

/**
 * Une copie de travail d'un dépôt, dans un dossier temporaire:
 * le dossier est alors supprimé. Les liens symboliques sont supprimés sans être suivis.
 *
 * @param root dossier qui contient les fichiers du dépôt
 */
public record Checkout(Path root) implements AutoCloseable {

    private static final System.Logger LOGGER = System.getLogger(Checkout.class.getName());

    public Checkout {
        Objects.requireNonNull(root, "root");
    }

    /** Supprime le dossier et tout ce qu'il contient. */
    @Override
    public void close() throws IOException {
        deleteTree(root);
    }

    /** Supprime un dossier sans jamais lever d'exception : une erreur est seulement journalisée. */
    public static void deleteQuietly(Path directory) {
        try {
            deleteTree(directory);
        } catch (IOException e) {
            LOGGER.log(System.Logger.Level.WARNING, "Dossier temporaire non supprimé : " + directory, e);
        }
    }

    private static void deleteTree(Path directory) throws IOException {
        if (!Files.exists(directory, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) {
                    throw error;
                }
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
