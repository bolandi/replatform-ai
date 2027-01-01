package ai.replatform.scan;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.nodeTypes.NodeWithTypeParameters;
import com.github.javaparser.ast.type.ArrayType;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.PrimitiveType;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.ast.type.VoidType;
import com.github.javaparser.ast.type.WildcardType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Works out which type a written name means, the way the compiler does, from the app's own types, the imports and
 * java.lang. Needs no library jars: a name that is not an app type is simply "not ours".
 */
final class Names {

    enum Kind { APP, LIBRARY, TYPE_VARIABLE, WILDCARD, UNKNOWN }

    record Resolved(Kind kind, String name) {
    }

    private final TypeIndex index;
    private final Map<String, Boolean> javaLang = new HashMap<>();

    Names(TypeIndex index) {
        this.index = index;
    }

    TypeIndex index() {
        return index;
    }

    /** Resolves a name written at {@code context}, such as {@code Item}, {@code Outer.Inner} or {@code java.util.List}. */
    Resolved resolve(String written, Node context) {
        int dot = written.indexOf('.');
        if (dot < 0) {
            Resolved r = resolveSimple(written, context, NodeSets.create());
            // A type name found nowhere in the app, written in a type that has a library supertype, is a member type
            // inherited from it, such as Entry in a class that implements Map.
            if (r.kind() == Kind.UNKNOWN && context instanceof ClassOrInterfaceType && inheritsFromLibrary(context)) {
                return new Resolved(Kind.LIBRARY, written);
            }
            return r;
        }
        String first = written.substring(0, dot);
        String rest = written.substring(dot);
        if (Character.isUpperCase(first.charAt(0))) {
            Resolved head = resolveSimple(first, context, NodeSets.create());
            if (head.kind() == Kind.APP) {
                String full = head.name() + rest;
                return index.decl(full).isPresent() ? new Resolved(Kind.APP, full) : new Resolved(Kind.UNKNOWN, written);
            }
            if (head.kind() == Kind.LIBRARY || head.kind() == Kind.WILDCARD) {
                return new Resolved(head.kind(), head.name() + rest);
            }
        }
        if (index.decl(written).isPresent()) {
            return new Resolved(Kind.APP, written);
        }
        return index.inAppPackage(written) ? new Resolved(Kind.UNKNOWN, written) : new Resolved(Kind.LIBRARY, written);
    }

    private Resolved resolveSimple(String name, Node context, Set<TypeDeclaration<?>> visiting) {
        for (Node n = context; n != null; n = n.getParentNode().orElse(null)) {
            if (n instanceof NodeWithTypeParameters<?> generic
                    && generic.getTypeParameters().stream().anyMatch(p -> p.getNameAsString().equals(name))) {
                return new Resolved(Kind.TYPE_VARIABLE, name);
            }
            if (n instanceof TypeDeclaration<?> type) {
                String found = memberType(type, name, visiting);
                if (found != null) {
                    return new Resolved(Kind.APP, found);
                }
            }
        }
        Optional<CompilationUnit> cu = context.findCompilationUnit();
        if (cu.isEmpty()) {
            return new Resolved(Kind.UNKNOWN, name);
        }
        String pkg = cu.get().getPackageDeclaration().map(p -> p.getNameAsString() + ".").orElse("");
        for (TypeDeclaration<?> top : cu.get().getTypes()) {
            if (top.getNameAsString().equals(name)) {
                return new Resolved(Kind.APP, pkg + name);
            }
        }
        for (ImportDeclaration imp : cu.get().getImports()) {
            if (!imp.isStatic() && !imp.isAsterisk() && imp.getName().getIdentifier().equals(name)) {
                String full = imp.getNameAsString();
                return new Resolved(index.decl(full).isPresent() ? Kind.APP : Kind.LIBRARY, full);
            }
        }
        if (index.decl(pkg + name).isPresent()) {
            return new Resolved(Kind.APP, pkg + name);
        }
        boolean libraryWildcard = false;
        for (ImportDeclaration imp : cu.get().getImports()) {
            if (imp.isStatic() || !imp.isAsterisk()) {
                continue;
            }
            String full = imp.getNameAsString() + "." + name;
            if (index.decl(full).isPresent()) {
                return new Resolved(Kind.APP, full);
            }
            if (!index.isAppPackage(imp.getNameAsString()) && index.decl(imp.getNameAsString()).isEmpty()) {
                libraryWildcard = true;
            }
        }
        if (isJavaLang(name)) {
            return new Resolved(Kind.LIBRARY, "java.lang." + name);
        }
        return new Resolved(libraryWildcard ? Kind.WILDCARD : Kind.UNKNOWN, name);
    }

    /** {@code name} as the type itself or a member type of {@code type}, including ones inherited from app types. */
    private String memberType(TypeDeclaration<?> type, String name, Set<TypeDeclaration<?>> visiting) {
        String typeName = index.nameOf(type);
        if (typeName == null || !visiting.add(type)) {
            return null;
        }
        if (type.getNameAsString().equals(name)) {
            return typeName;
        }
        for (var member : type.getMembers()) {
            if (member instanceof TypeDeclaration<?> nested && nested.getNameAsString().equals(name)) {
                return typeName + "." + name;
            }
        }
        for (ClassOrInterfaceType sup : supertypes(type)) {
            // A copy, so names looked up while resolving this supertype do not hide types from later lookups.
            Resolved r = resolveSupertype(sup, NodeSets.copyOf(visiting));
            if (r.kind() == Kind.APP) {
                TypeDeclaration<?> decl = index.decl(r.name()).orElse(null);
                if (decl != null) {
                    String found = memberType(decl, name, visiting);
                    if (found != null && !found.equals(r.name())) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    private Resolved resolveSupertype(ClassOrInterfaceType type, Set<TypeDeclaration<?>> visiting) {
        String written = type.getNameWithScope();
        // Supertypes are resolved from outside the type, so its own member types do not shadow them.
        Node context = type.getParentNode().flatMap(Node::getParentNode).orElse(type);
        return written.contains(".") ? resolve(written, context) : resolveSimple(written, context, visiting);
    }

    private boolean inheritsFromLibrary(Node context) {
        for (Node n = context; n != null; n = n.getParentNode().orElse(null)) {
            if (n instanceof TypeDeclaration<?> type && hasLibrarySupertype(type, NodeSets.create())) {
                return true;
            }
        }
        return false;
    }

    private boolean hasLibrarySupertype(TypeDeclaration<?> type, Set<TypeDeclaration<?>> visiting) {
        if (!visiting.add(type)) {
            return false;
        }
        for (ClassOrInterfaceType sup : supertypes(type)) {
            Resolved r = resolveSupertype(sup, NodeSets.create());
            if (r.kind() == Kind.LIBRARY || r.kind() == Kind.WILDCARD) {
                return true;
            }
            TypeDeclaration<?> decl = r.kind() == Kind.APP ? index.decl(r.name()).orElse(null) : null;
            if (decl != null && hasLibrarySupertype(decl, visiting)) {
                return true;
            }
        }
        return false;
    }

    /** Extended and implemented types of a declaration. */
    static List<ClassOrInterfaceType> supertypes(TypeDeclaration<?> type) {
        List<ClassOrInterfaceType> result = new ArrayList<>();
        if (type instanceof ClassOrInterfaceDeclaration c) {
            result.addAll(c.getExtendedTypes());
            result.addAll(c.getImplementedTypes());
        } else if (type instanceof EnumDeclaration e) {
            result.addAll(e.getImplementedTypes());
        } else if (type instanceof RecordDeclaration r) {
            result.addAll(r.getImplementedTypes());
        }
        return result;
    }

    /** The type a written type means; empty when the name cannot be placed at all. */
    Optional<JType> type(Type type) {
        if (type instanceof ArrayType array) {
            return type(array.getElementType()).map(t -> t.withDims(array.getArrayLevel()));
        }
        if (type instanceof PrimitiveType || type instanceof VoidType) {
            return Optional.of(JType.other(type.asString()));
        }
        if (type instanceof WildcardType wildcard) {
            return wildcard.getExtendedType().map(t -> (Type) t).or(() -> wildcard.getSuperType().map(t -> (Type) t))
                    .flatMap(this::type).or(() -> Optional.of(JType.OTHER));
        }
        if (!(type instanceof ClassOrInterfaceType c)) {
            return Optional.empty();
        }
        List<JType> args = new ArrayList<>();
        c.getTypeArguments().ifPresent(list -> list.forEach(a -> args.add(type(a).orElse(JType.OTHER))));
        Resolved r = resolve(c.getNameWithScope(), c);
        return switch (r.kind()) {
            case APP -> Optional.of(JType.app(r.name(), args));
            case LIBRARY, WILDCARD, TYPE_VARIABLE -> Optional.of(JType.other(r.name(), args));
            case UNKNOWN -> Optional.empty();
        };
    }

    private boolean isJavaLang(String name) {
        return javaLang.computeIfAbsent(name, n -> {
            try {
                Class.forName("java.lang." + n, false, ClassLoader.getPlatformClassLoader());
                return true;
            } catch (ClassNotFoundException | LinkageError e) {
                return false;
            }
        });
    }
}
