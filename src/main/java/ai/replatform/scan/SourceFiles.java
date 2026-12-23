package ai.replatform.scan;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Finds the Java files a scan reads. Build output, version-control folders and src/test are skipped. */
final class SourceFiles {
    private static final Set<String> SKIPPED_DIRS = Set.of(
            ".git", ".svn", ".hg", ".idea", ".gradle", ".mvn", "target", "build", "out", "bin", "node_modules");

    private final Path root;

    SourceFiles(Path root) {
        this.root = root;
    }

    List<Path> javaFiles() {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .filter(this::keep)
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    String relative(Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private boolean keep(Path file) {
        Path rel = root.relativize(file);
        for (int i = 0; i < rel.getNameCount() - 1; i++) {
            String part = rel.getName(i).toString();
            if (SKIPPED_DIRS.contains(part)) {
                return false;
            }
            if (part.equals("test") && i > 0 && rel.getName(i - 1).toString().equals("src")) {
                return false;
            }
        }
        return true;
    }
}
