package ai.replatform.cli;

import java.io.PrintStream;
import java.util.Arrays;
import java.util.Optional;

/** Entry point: {@code java -jar replatform.jar <command> [options]}. */
public final class Main {

    static final int OK = 0;
    static final int FAILED = 1;
    static final int USAGE_ERROR = 2;
    static final int NOT_IMPLEMENTED = 3;

    private Main() {
    }

    public static void main(String[] args) {
        System.exit(run(System.out, System.err, args));
    }

    static int run(PrintStream out, PrintStream err, String... args) {
        if (args.length == 0) {
            printUsage(err);
            return USAGE_ERROR;
        }
        switch (args[0]) {
            case "-h", "--help" -> {
                printUsage(out);
                return OK;
            }
            case "-V", "--version" -> {
                out.println("replatform " + version());
                return OK;
            }
            default -> {
                return runCommand(out, err, args);
            }
        }
    }

    private static int runCommand(PrintStream out, PrintStream err, String... args) {
        String name = args[0];
        Optional<Command> command = Command.find(name);
        if (command.isEmpty()) {
            err.println("Unknown command: " + name);
            printUsage(err);
            return USAGE_ERROR;
        }
        if (command.get() == Command.SCAN) {
            return ScanCommand.run(out, err, Arrays.copyOfRange(args, 1, args.length));
        }
        err.println(name + " is not implemented yet");
        return NOT_IMPLEMENTED;
    }

    private static void printUsage(PrintStream stream) {
        stream.println("Usage: java -jar replatform.jar <command> [options]");
        stream.println();
        stream.println("Commands:");
        for (Command command : Command.values()) {
            stream.printf("  %-7s %s%n", command.label, command.description);
        }
        stream.println();
        stream.println("Options:");
        stream.println("  -h, --help     Show this help");
        stream.println("  -V, --version  Show the version");
    }

    private static String version() {
        String version = Main.class.getPackage().getImplementationVersion();
        return version == null ? "dev" : version;
    }
}
