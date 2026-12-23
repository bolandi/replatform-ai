package ai.replatform.model;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/** Reads and writes {@code map.json}. Lists are always written sorted, so two scans of the same code diff cleanly. */
public final class MapJson {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private MapJson() {
    }

    public static AppMap sorted(AppMap map) {
        return new AppMap(map.app(), map.scannedAt(),
                map.nodes().stream().sorted(Comparator.comparing(Node::id)).toList(),
                map.edges().stream()
                        .sorted(Comparator.comparing(Edge::from).thenComparing(Edge::to).thenComparing(Edge::kind))
                        .toList(),
                map.unresolved().stream().distinct()
                        .sorted(Comparator.comparing(Unresolved::in).thenComparing(Unresolved::symbol)
                                .thenComparing(Unresolved::reason))
                        .toList());
    }

    public static String toJson(AppMap map) {
        try {
            return MAPPER.writeValueAsString(sorted(map)) + "\n";
        } catch (IOException e) {
            throw new IllegalStateException("Could not write map", e);
        }
    }

    public static void write(AppMap map, Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(file, toJson(map));
    }

    public static AppMap read(Path file) throws IOException {
        return MAPPER.readValue(file.toFile(), AppMap.class);
    }
}
