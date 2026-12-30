package ai.replatform.scan;

import ai.replatform.model.AppMap;
import ai.replatform.model.Edge;
import ai.replatform.model.MapJson;
import ai.replatform.model.Node;
import ai.replatform.model.Unresolved;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScannerTest {

    static final Path FIXTURE = Path.of("src/test/resources/fixture-app");
    private static final String P = "com.example.shop.";
    private static final Scanner.Options FIXED = new Scanner.Options("shop", "2026-01-01T00:00:00Z");

    private static AppMap shop;

    @BeforeAll
    static void scanFixture() throws IOException {
        shop = new Scanner(FIXED).scan(FIXTURE);
    }

    @Test
    void findsEveryTopLevelTypeAndSkipsTests() {
        assertEquals(13, shop.nodes().size());
        assertFalse(ids().contains(P + "CatalogServiceTest"));
        assertFalse(ids().contains(P + "model.Product.Builder"), "nested types belong to their top-level type");
    }

    @Test
    void recordsKindRoleAndFile() {
        Node product = node("model.Product");
        assertEquals("class", product.kind());
        assertEquals("entity", product.role());
        assertEquals("com.example.shop.model", product.pkg());
        assertEquals("src/main/java/com/example/shop/model/Product.java", product.file());
        assertEquals("record", node("model.Order").kind());
        assertEquals("interface", node("repo.OrderMapper").kind());
        assertEquals("controller", node("web.CatalogController").role());
        assertNull(node("model.AuditEvent").role(), "a Morphia @Entity is not a JPA entity");
    }

    @Test
    void findsInheritance() {
        assertTrue(links().contains("model.Product -> model.BaseEntity extends"));
        assertTrue(links().contains("repo.JdbcProductRepository -> repo.ProductRepository implements"));
    }

    @Test
    void findsInjectionThroughConstructorAndField() {
        assertTrue(links().contains("service.CatalogService -> repo.ProductRepository injects"));
        assertTrue(links().contains("web.CatalogController -> service.CatalogService injects"));
        assertTrue(links().contains("service.OrderService -> repo.OrderMapper injects"));
    }

    @Test
    void countsCalls() {
        assertEquals(3, count("service.CatalogService", "repo.ProductRepository", Edge.CALLS));
        assertEquals(2, count("web.OrderPage", "model.Limits", Edge.CALLS), "two reads of a constant");
    }

    @Test
    void followsReturnTypesAndLambdasToTypesNeverNamed() {
        // orderService.load(id).products().forEach(p -> p.getName()): Order and Product are never written.
        assertTrue(links().contains("web.OrderPage -> model.Order calls"));
        assertTrue(links().contains("web.OrderPage -> model.Product calls"));
    }

    @Test
    void nestedTypeCountsAsItsOuterType() {
        // new Product.Builder().build()
        assertEquals(2, count("repo.JdbcProductRepository", "model.Product", Edge.CALLS));
    }

    @Test
    void reportsWhatItCannotFollow() {
        Set<String> broken = shop.unresolved().stream()
                .filter(u -> u.in().equals(P + "web.Broken"))
                .map(u -> u.symbol() + " " + u.reason())
                .collect(Collectors.toSet());
        assertEquals(Set.of("Missing unknown-type", "helper(...) unknown-method", "mystery.run(...) unknown-receiver"),
                broken);
        assertTrue(shop.unresolved().contains(
                new Unresolved(P + "web.CatalogController", "Class.forName(...)", Reasons.REFLECTION)));
    }

    @Test
    void libraryTypesAreNotLinksAndNotProblems() {
        assertTrue(shop.edges().stream().allMatch(e -> e.from().startsWith(P) && e.to().startsWith(P)));
        assertTrue(shop.unresolved().stream().noneMatch(u -> u.symbol().contains("List")
                || u.symbol().contains("String")));
    }

    @Test
    void writesTheSameJsonEveryTime() throws IOException {
        AppMap again = new Scanner(FIXED).scan(FIXTURE);
        assertEquals(MapJson.toJson(shop), MapJson.toJson(again));
    }

    @Test
    void jsonReadsBackUnchanged(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("map.json");
        MapJson.write(shop, file);
        assertEquals(shop, MapJson.read(file));
        assertTrue(Files.readString(file).contains("\"package\" : \"com.example.shop.model\""));
    }

    @Test
    void resolvesSiblingNestedTypes(@TempDir Path dir) throws IOException {
        write(dir, "a/Outer.java", """
                package a;
                public class Outer {
                    static class Handler implements Runnable {
                        public void run() { Listener l = new Listener(); l.listen(); }
                    }
                    private static class Listener { void listen() { } }
                }
                """);
        write(dir, "a/User.java", """
                package a;
                public class User { void use() { new Outer.Handler().run(); } }
                """);
        AppMap map = new Scanner(FIXED).scan(dir);
        assertEquals(List.of(), map.unresolved());
        assertTrue(map.edges().contains(new Edge("a.User", "a.Outer", Edge.CALLS, 2)));
    }

    @Test
    void handlesFullyQualifiedLibraryCalls(@TempDir Path dir) throws IOException {
        write(dir, "a/Host.java", """
                package a;
                public class Host {
                    String name() throws Exception { return java.net.InetAddress.getLocalHost().getHostName(); }
                }
                """);
        assertEquals(List.of(), new Scanner(FIXED).scan(dir).unresolved());
    }

    @Test
    void reportsReflectionOnlyOnReflectionTypes(@TempDir Path dir) throws IOException {
        write(dir, "a/Payment.java", "package a; public class Payment { String getMethod() { return null; } }");
        Map<String, String> calls = Map.of(
                "Invoke", "Object x(Object o, java.lang.reflect.Method m) throws Exception { return m.invoke(o); }",
                "Find", "Object x(Object o) throws Exception { return o.getClass().getMethod(\"run\"); }",
                "Make", "Object x() throws Exception { return Class.forName(\"a.Make\"); }",
                "Trace", "Object x(javax.interceptor.InvocationContext ctx) { return ctx.getMethod().getName(); }",
                "Pay", "Object x(Payment p) { return p.getMethod(); }",
                "Charsets", "Object x() { return java.nio.charset.Charset.forName(\"UTF-8\"); }",
                "Self", "Object x() { return invoke(); } Object invoke() { return null; }");
        calls.forEach((name, body) -> {
            try {
                write(dir, "a/" + name + ".java", "package a; public class " + name + " { " + body + " }");
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        Set<String> reported = new Scanner(FIXED).scan(dir).unresolved().stream()
                .filter(u -> u.reason().equals(Reasons.REFLECTION))
                .map(Unresolved::in)
                .collect(Collectors.toSet());
        assertEquals(Set.of("a.Invoke", "a.Find", "a.Make"), reported);
    }

    @Test
    void reportsFilesThatDoNotParseAndDuplicateTypes(@TempDir Path dir) throws IOException {
        write(dir, "a/Bad.java", "package a; public class Bad { void x( }");
        write(dir, "a/One.java", "package a; public class One { }");
        write(dir, "b/One.java", "package a; public class One { }");
        AppMap map = new Scanner(FIXED).scan(dir);
        Map<String, String> reasons = map.unresolved().stream()
                .collect(Collectors.toMap(Unresolved::in, Unresolved::reason));
        assertEquals(Reasons.PARSE_ERROR, reasons.get("a/Bad.java"));
        assertEquals(Reasons.DUPLICATE_TYPE, reasons.get("a.One"));
        assertEquals(List.of("a.One"), map.nodes().stream().map(Node::id).toList());
    }

    private static void write(Path dir, String file, String source) throws IOException {
        Path path = dir.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, source);
    }

    private static Set<String> ids() {
        return shop.nodes().stream().map(Node::id).collect(Collectors.toSet());
    }

    private static Node node(String shortId) {
        return shop.nodes().stream().filter(n -> n.id().equals(P + shortId)).findFirst().orElseThrow();
    }

    private static Set<String> links() {
        return shop.edges().stream()
                .map(e -> e.from().replace(P, "") + " -> " + e.to().replace(P, "") + " " + e.kind())
                .collect(Collectors.toSet());
    }

    private static int count(String from, String to, String kind) {
        return shop.edges().stream()
                .filter(e -> e.from().equals(P + from) && e.to().equals(P + to) && e.kind().equals(kind))
                .mapToInt(Edge::count).sum();
    }
}
