package ai.replatform.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainTest {

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    @Test
    void helpListsEveryCommand() {
        assertEquals(Main.OK, run("--help"));
        for (Command command : Command.values()) {
            assertTrue(text(out).contains(command.label), () -> command.label + " missing from:\n" + text(out));
        }
        assertEquals("", text(err));
    }

    @Test
    void versionIsPrinted() {
        assertEquals(Main.OK, run("--version"));
        assertTrue(text(out).startsWith("replatform "));
    }

    @Test
    void noArgumentsPrintsUsageAsAnError() {
        assertEquals(Main.USAGE_ERROR, run());
        assertTrue(text(err).startsWith("Usage:"));
        assertEquals("", text(out));
    }

    @Test
    void unknownCommandIsNamedInTheError() {
        assertEquals(Main.USAGE_ERROR, run("scna"));
        assertTrue(text(err).startsWith("Unknown command: scna"));
    }

    @ParameterizedTest
    @EnumSource(value = Command.class, mode = EnumSource.Mode.EXCLUDE, names = "SCAN")
    void unfinishedCommandsSaySo(Command command) {
        assertEquals(Main.NOT_IMPLEMENTED, run(command.label));
        assertTrue(text(err).contains(command.label + " is not implemented yet"));
    }

    @Test
    void scanWritesMapJson(@TempDir Path dir) throws IOException {
        Path map = dir.resolve("map.json");
        assertEquals(Main.OK, run("scan", "src/test/resources/fixture-app", "--out", map.toString(), "--app", "shop"));
        assertTrue(text(out).startsWith("13 types in 4 packages"), text(out));
        assertTrue(Files.readString(map).contains("\"app\" : \"shop\""));
    }

    @Test
    void scanNeedsAFolder() {
        assertEquals(Main.USAGE_ERROR, run("scan"));
        assertTrue(text(err).startsWith("Missing the folder to scan"));
    }

    @Test
    void scanRejectsAMissingFolder() {
        assertEquals(Main.USAGE_ERROR, run("scan", "no/such/folder"));
        assertTrue(text(err).startsWith("Not a folder: no/such/folder"));
    }

    @Test
    void scanRejectsUnknownOptions() {
        assertEquals(Main.USAGE_ERROR, run("scan", "src", "--fast"));
        assertTrue(text(err).startsWith("Unexpected argument: --fast"));
    }

    private int run(String... args) {
        return Main.run(print(out), print(err), args);
    }

    private static PrintStream print(ByteArrayOutputStream bytes) {
        return new PrintStream(bytes, true, StandardCharsets.UTF_8);
    }

    private static String text(ByteArrayOutputStream bytes) {
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
