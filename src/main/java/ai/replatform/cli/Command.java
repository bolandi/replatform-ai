package ai.replatform.cli;

import java.util.Arrays;
import java.util.Optional;

/** The stages of the tool, in the order they are run. */
enum Command {
    SCAN("scan", "Read a codebase and write map.json"),
    MAP("map", "Turn map.json into an offline HTML page"),
    PICK("pick", "Rank modules, safest to move first"),
    LOCK("lock", "Generate tests that record what a module does today"),
    PROVE("prove", "Replay requests to the old and new versions and list differences");

    final String label;
    final String description;

    Command(String label, String description) {
        this.label = label;
        this.description = description;
    }

    static Optional<Command> find(String label) {
        return Arrays.stream(values()).filter(c -> c.label.equals(label)).findFirst();
    }
}
