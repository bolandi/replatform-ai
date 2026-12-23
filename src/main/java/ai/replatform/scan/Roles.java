package ai.replatform.scan;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The role a type declares through annotations or well-known supertypes: service, controller, entity and so on. */
final class Roles {

    private static final Map<String, String> BY_ANNOTATION = Map.ofEntries(
            Map.entry("Entity", "entity"),
            Map.entry("Embeddable", "embeddable"),
            Map.entry("MappedSuperclass", "mapped-superclass"),
            Map.entry("Service", "service"),
            Map.entry("Repository", "repository"),
            Map.entry("Mapper", "mapper"),
            Map.entry("Controller", "controller"),
            Map.entry("RestController", "controller"),
            Map.entry("ControllerAdvice", "controller"),
            Map.entry("Path", "controller"),
            Map.entry("WebServlet", "servlet"),
            Map.entry("Component", "component"),
            Map.entry("Named", "component"),
            Map.entry("Configuration", "configuration"),
            Map.entry("SpringBootApplication", "configuration"),
            Map.entry("Stateless", "ejb"),
            Map.entry("Stateful", "ejb"),
            Map.entry("Singleton", "ejb"),
            Map.entry("MessageDriven", "ejb"));

    /** Count only when imported from JPA: other libraries (Morphia, for one) have their own @Entity. */
    private static final Set<String> JPA_ONLY = Set.of("Entity", "Embeddable", "MappedSuperclass");
    private static final Set<String> JPA_PACKAGES = Set.of("javax.persistence", "jakarta.persistence");

    private static final Set<String> SPRING_DATA = Set.of(
            "Repository", "CrudRepository", "ListCrudRepository", "PagingAndSortingRepository",
            "ListPagingAndSortingRepository", "JpaRepository", "MongoRepository");

    /** Roles whose objects Spring creates, so a single constructor is used for injection without @Autowired. */
    static final Set<String> SPRING_MANAGED = Set.of("service", "repository", "controller", "component",
            "configuration");

    private Roles() {
    }

    static String of(TypeDeclaration<?> decl) {
        for (AnnotationExpr annotation : decl.getAnnotations()) {
            String name = annotation.getName().getIdentifier();
            String role = BY_ANNOTATION.get(name);
            if (role != null && (!JPA_ONLY.contains(name) || isFrom(annotation, JPA_PACKAGES))) {
                return role;
            }
        }
        if (decl instanceof ClassOrInterfaceDeclaration c) {
            for (ClassOrInterfaceType ext : c.getExtendedTypes()) {
                String name = ext.getName().getIdentifier();
                if (c.isInterface() && SPRING_DATA.contains(name)) {
                    return "repository";
                }
                if (name.equals("HttpServlet")) {
                    return "servlet";
                }
            }
        }
        return null;
    }

    /** True when the annotation is written with, or imported from, one of {@code packages}. */
    private static boolean isFrom(AnnotationExpr annotation, Set<String> packages) {
        String written = annotation.getNameAsString();
        int dot = written.lastIndexOf('.');
        if (dot >= 0) {
            return packages.contains(written.substring(0, dot));
        }
        Optional<CompilationUnit> cu = annotation.findCompilationUnit();
        if (cu.isEmpty()) {
            return false;
        }
        for (ImportDeclaration imp : cu.get().getImports()) {
            if (!imp.isStatic() && !imp.isAsterisk() && imp.getName().getIdentifier().equals(written)) {
                return imp.getName().getQualifier().map(q -> packages.contains(q.asString())).orElse(false);
            }
        }
        return cu.get().getImports().stream()
                .anyMatch(imp -> !imp.isStatic() && imp.isAsterisk() && packages.contains(imp.getNameAsString()));
    }
}
