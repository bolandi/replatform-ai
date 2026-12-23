package ai.replatform.scan;

import com.github.javaparser.ast.body.TypeDeclaration;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Every type the app declares, nested ones included, by qualified name. */
final class TypeIndex {
    private final Map<String, TypeDeclaration<?>> declByName = new HashMap<>();
    private final Map<String, String> ownerByName = new HashMap<>();
    private final Map<TypeDeclaration<?>, String> nameByDecl = new IdentityHashMap<>();
    private final Set<String> packages = new HashSet<>();

    void add(ParsedType type) {
        packages.add(type.pkg());
        register(type.decl(), type.id(), type.id());
    }

    private void register(TypeDeclaration<?> decl, String name, String owner) {
        declByName.put(name, decl);
        ownerByName.put(name, owner);
        nameByDecl.put(decl, name);
        for (var member : decl.getMembers()) {
            if (member instanceof TypeDeclaration<?> nested) {
                register(nested, name + "." + nested.getNameAsString(), owner);
            }
        }
    }

    Optional<TypeDeclaration<?>> decl(String name) {
        return Optional.ofNullable(declByName.get(name));
    }

    /** The top-level type that declares {@code name}: itself, or the type it is nested in. */
    String owner(String name) {
        return ownerByName.get(name);
    }

    /** Qualified name of a type declared in the app, or null for a local or anonymous class. */
    String nameOf(TypeDeclaration<?> decl) {
        return nameByDecl.get(decl);
    }

    /** True when {@code name} is an app package or starts with one, so it cannot be a library name. */
    boolean inAppPackage(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 && packages.contains(name.substring(0, dot));
    }

    boolean isAppPackage(String name) {
        return packages.contains(name);
    }
}
