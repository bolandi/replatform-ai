package ai.replatform.cli;

import ai.replatform.model.AppMap;
import ai.replatform.model.MapJson;
import ai.replatform.scan.Scanner;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** {@code scan <folder> [--out map.json] [--app name]}: reads Java source and writes map.json. */
final class ScanCommand {

    private ScanCommand() {
    }

    static int run(PrintStream out, PrintStream err, String... args) {
        String folder = null;
        String output = "map.json";
        String app = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-h", "--help" -> {
                    printUsage(out);
                    return Main.OK;
                }
                case "-o", "--out", "--app" -> {
                    if (i + 1 >= args.length) {
                        err.println("Missing value for " + args[i]);
                        printUsage(err);
                        return Main.USAGE_ERROR;
                    }
                    if (args[i].equals("--app")) {
                        app = args[++i];
                    } else {
                        output = args[++i];
                    }
                }
                default -> {
                    if (args[i].startsWith("-") || folder != null) {
                        err.println("Unexpected argument: " + args[i]);
                        printUsage(err);
                        return Main.USAGE_ERROR;
                    }
                    folder = args[i];
                }
            }
        }
        if (folder == null) {
            err.println("Missing the folder to scan");
            printUsage(err);
            return Main.USAGE_ERROR;
        }
        Path source = Path.of(folder);
        if (!Files.isDirectory(source)) {
            err.println("Not a folder: " + folder);
            return Main.USAGE_ERROR;
        }
        try {
            AppMap map = new Scanner(new Scanner.Options(app, null)).scan(source);
            MapJson.write(map, Path.of(output));
            long packages = map.nodes().stream().map(n -> n.pkg()).distinct().count();
            out.printf("%d types in %d packages, %d links, %d unresolved. Wrote %s%n",
                    map.nodes().size(), packages, map.edges().size(), map.unresolved().size(), output);
            return Main.OK;
        } catch (IOException e) {
            err.println("Scan failed: " + e.getMessage());
            return Main.FAILED;
        }
    }

    private static void printUsage(PrintStream stream) {
        stream.println("Usage: java -jar replatform.jar scan <folder> [options]");
        stream.println();
        stream.println("Reads the Java source under <folder> (src/test is skipped) and writes map.json.");
        stream.println();
        stream.println("Options:");
        stream.println("  -o, --out <file>  Where to write the map (default: map.json)");
        stream.println("      --app <name>  App name in the map (default: the folder name)");
        stream.println("  -h, --help        Show this help");
    }
}
