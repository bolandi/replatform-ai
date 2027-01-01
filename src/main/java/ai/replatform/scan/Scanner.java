package ai.replatform.scan;

import ai.replatform.model.AppMap;
import ai.replatform.model.MapJson;
import ai.replatform.model.Node;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ParserConfiguration.LanguageLevel;
import com.github.javaparser.Processor;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.validator.postprocessors.Java21PostProcessor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Scans a folder of Java source into an {@link AppMap}: the app's types, the links between them, and everything
 * that could not be followed. Needs only the source: no build, no library jars.
 */
public final class Scanner {

    /**
     * @param app       app name; null means the folder name
     * @param scannedAt time to record; null means now (tests pass a fixed value)
     */
    public record Options(String app, String scannedAt) {
        public static Options defaults() {
            return new Options(null, null);
        }
    }

    private final Options options;

    public Scanner(Options options) {
        this.options = options;
    }

    public AppMap scan(Path folder) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            throw new IOException("Not a folder: " + folder);
        }
        SourceFiles files = new SourceFiles(root);
        Problems problems = new Problems();
        List<ParsedType> types = parse(files, problems);

        TypeIndex index = new TypeIndex();
        types.forEach(index::add);
        Names names = new Names(index);
        EdgeCounter edges = new EdgeCounter();
        ClassScanner classes = new ClassScanner(names, new Typer(names), problems, edges);
        List<Node> nodes = new ArrayList<>();
        for (ParsedType type : types) {
            nodes.add(classes.scan(type));
        }

        String app = options.app() != null ? options.app()
                : root.getFileName() == null ? "app" : root.getFileName().toString();
        String scannedAt = options.scannedAt() != null ? options.scannedAt()
                : Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        return MapJson.sorted(new AppMap(app, scannedAt, nodes, edges.edges(), problems.list()));
    }

    private static List<ParsedType> parse(SourceFiles files, Problems problems) throws IOException {
        JavaParser parser = new JavaParser(config(LanguageLevel.JAVA_21, true));
        // A file that does not parse as Java 21 is tried as Java 8, where some later keywords are plain names.
        JavaParser legacy = new JavaParser(config(LanguageLevel.JAVA_8, false));
        List<ParsedType> types = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Path file : files.javaFiles()) {
            String rel = files.relative(file);
            String source = read(file);
            ParseResult<CompilationUnit> result = parser.parse(source);
            if (!result.isSuccessful()) {
                ParseResult<CompilationUnit> retry = legacy.parse(source);
                if (retry.isSuccessful()) {
                    result = retry;
                }
            }
            if (!result.isSuccessful() || result.getResult().isEmpty()) {
                String message = result.getProblems().isEmpty() ? "could not parse" : result.getProblem(0).getMessage();
                problems.add(rel, message.lines().findFirst().orElse(message), Reasons.PARSE_ERROR);
                continue;
            }
            CompilationUnit cu = result.getResult().get();
            String pkg = cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");
            for (TypeDeclaration<?> decl : cu.getTypes()) {
                String id = pkg.isEmpty() ? decl.getNameAsString() : pkg + "." + decl.getNameAsString();
                if (!seen.add(id)) {
                    problems.add(id, rel, Reasons.DUPLICATE_TYPE);
                    continue;
                }
                types.add(new ParsedType(id, pkg, decl, cu, rel));
            }
        }
        return types;
    }

    /**
     * Parses at {@code level} without JavaParser's checks that the code follows that Java version's rules: the
     * scanner is not a compiler, and the checks took most of the parse time. The one step kept, with
     * {@code varTypes}, turns {@code var} into a var type. The other default steps are for comments, line endings,
     * Unicode escapes and printing, none of which the scanner uses.
     */
    private static ParserConfiguration config(LanguageLevel level, boolean varTypes) {
        ParserConfiguration config = new ParserConfiguration().setLanguageLevel(level).setAttributeComments(false);
        config.getProcessors().clear();
        if (varTypes) {
            config.getProcessors().add(() -> new Processor() {
                @Override
                public void postProcess(ParseResult<? extends com.github.javaparser.ast.Node> result,
                                        ParserConfiguration configuration) {
                    new Java21PostProcessor().postProcess(result, configuration);
                }
            });
        }
        return config;
    }

    /** Reads UTF-8, falling back to ISO-8859-1 for older code saved in a legacy encoding. */
    private static String read(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }
}
