package ai.replatform.scan;

import ai.replatform.model.Edge;
import ai.replatform.model.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.AnnotationDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.MethodReferenceExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.TypeExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.Type;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Finds the node and the outgoing links of one top-level type. */
final class ClassScanner {

    private static final Set<String> INJECT_ANNOTATIONS = Set.of("Autowired", "Inject", "Resource", "EJB");

    private static final Set<String> REFLECTION_METHODS = Set.of(
            "forName", "newInstance", "getMethod", "getDeclaredMethod", "getDeclaredConstructor",
            "getConstructor", "getField", "getDeclaredField", "invoke", "newProxyInstance");

    private static final Set<String> REFLECTION_TYPES = Set.of(
            "java.lang.Class", "java.lang.reflect.Method", "java.lang.reflect.Constructor",
            "java.lang.reflect.Field", "java.lang.reflect.Proxy");

    private final Names names;
    private final Typer typer;
    private final TypeIndex index;
    private final Problems problems;
    private final EdgeCounter edges;

    ClassScanner(Names names, Typer typer, Problems problems, EdgeCounter edges) {
        this.names = names;
        this.typer = typer;
        this.index = names.index();
        this.problems = problems;
        this.edges = edges;
    }

    Node scan(ParsedType type) {
        TypeDeclaration<?> decl = type.decl();
        String id = type.id();
        String role = Roles.of(decl);

        Set<ClassOrInterfaceType> inheritance = inheritance(decl, id);
        typeUses(decl, id, inheritance);
        calls(decl, id);
        injection(decl, id, role);
        reflection(decl, id);

        int lines = decl.getRange().map(r -> r.end.line - r.begin.line + 1).orElse(0);
        return new Node(id, kind(decl), type.pkg(), lines, role, type.file());
    }

    static String kind(TypeDeclaration<?> decl) {
        if (decl instanceof ClassOrInterfaceDeclaration c) {
            return c.isInterface() ? "interface" : "class";
        }
        if (decl instanceof EnumDeclaration) {
            return "enum";
        }
        if (decl instanceof RecordDeclaration) {
            return "record";
        }
        if (decl instanceof AnnotationDeclaration) {
            return "annotation";
        }
        return "class";
    }

    /** Adds extends and implements links, for nested types too. Returns the written supertypes. */
    private Set<ClassOrInterfaceType> inheritance(TypeDeclaration<?> root, String id) {
        Set<ClassOrInterfaceType> written = NodeSets.create();
        for (TypeDeclaration<?> decl : root.findAll(TypeDeclaration.class)) {
            List<ClassOrInterfaceType> extended = decl instanceof ClassOrInterfaceDeclaration c
                    ? c.getExtendedTypes() : List.of();
            boolean isInterface = decl instanceof ClassOrInterfaceDeclaration c && c.isInterface();
            for (ClassOrInterfaceType sup : Names.supertypes(decl)) {
                written.add(sup);
                boolean extendsLink = isInterface || extended.stream().anyMatch(e -> e == sup);
                appType(sup, id).ifPresent(to -> edges.add(id, to, extendsLink ? Edge.EXTENDS : Edge.IMPLEMENTS));
            }
        }
        return written;
    }

    /** Every app type named in the source, other than as a supertype or as the qualifier of another type name. */
    private void typeUses(TypeDeclaration<?> root, String id, Set<ClassOrInterfaceType> inheritance) {
        for (ClassOrInterfaceType type : root.findAll(ClassOrInterfaceType.class)) {
            if (isQualifierOfAnotherType(type) || insideSupertype(type, inheritance) || isVariableScope(type)) {
                continue;
            }
            appType(type, id).ifPresent(to -> edges.add(id, to, Edge.USES_TYPE));
        }
        for (AnnotationExpr annotation : root.findAll(AnnotationExpr.class)) {
            appOwner(annotation.getNameAsString(), annotation).ifPresent(to -> edges.add(id, to, Edge.USES_TYPE));
        }
    }

    private static boolean isQualifierOfAnotherType(ClassOrInterfaceType type) {
        return type.getParentNode().orElse(null) instanceof ClassOrInterfaceType parent
                && parent.getScope().map(s -> s == type).orElse(false);
    }

    /**
     * The {@code x} of a method reference {@code x::m} when x is a variable. JavaParser cannot tell a variable from a
     * type there, and reads both as a type name.
     */
    private boolean isVariableScope(ClassOrInterfaceType type) {
        return type.getScope().isEmpty() && type.getTypeArguments().isEmpty()
                && type.getParentNode().orElse(null) instanceof TypeExpr t
                && t.getParentNode().orElse(null) instanceof MethodReferenceExpr ref && ref.getScope() == t
                && typer.declares(type.getNameAsString(), ref);
    }

    /** A supertype itself, or its qualifier; type arguments of a supertype (List&lt;Foo&gt;) still count as uses. */
    private static boolean insideSupertype(ClassOrInterfaceType type, Set<ClassOrInterfaceType> inheritance) {
        com.github.javaparser.ast.Node node = type;
        while (node instanceof ClassOrInterfaceType t) {
            if (inheritance.contains(t)) {
                return true;
            }
            com.github.javaparser.ast.Node parent = t.getParentNode().orElse(null);
            if (!(parent instanceof ClassOrInterfaceType p) || p.getScope().map(s -> s != t).orElse(true)) {
                return false;
            }
            node = parent;
        }
        return false;
    }

    /** The top-level app type a written type refers to. Names that cannot be placed are reported. */
    private Optional<String> appType(ClassOrInterfaceType type, String in) {
        Names.Resolved r = names.resolve(type.getNameWithScope(), type);
        switch (r.kind()) {
            case APP -> {
                return Optional.of(index.owner(r.name()));
            }
            case UNKNOWN -> problems.add(in, type.getNameWithScope(), Reasons.UNKNOWN_TYPE);
            case WILDCARD -> problems.add(in, type.getNameWithScope(), Reasons.WILDCARD_IMPORT);
            default -> {
            }
        }
        return Optional.empty();
    }

    /** The top-level app type a name written at {@code context} refers to, if any. Nothing is reported. */
    private Optional<String> appOwner(String written, com.github.javaparser.ast.Node context) {
        Names.Resolved r = names.resolve(written, context);
        return r.kind() == Names.Kind.APP ? Optional.of(index.owner(r.name())) : Optional.empty();
    }

    private void calls(TypeDeclaration<?> decl, String id) {
        for (MethodCallExpr call : decl.findAll(MethodCallExpr.class)) {
            if (call.getScope().isPresent()) {
                Optional<JType> receiver = typer.typeOf(call.getScope().get());
                if (receiver.isEmpty()) {
                    problems.add(id, describe(call), Reasons.UNKNOWN_RECEIVER);
                } else if (receiver.get().isApp()) {
                    edges.add(id, index.owner(receiver.get().name()), Edge.CALLS);
                }
            } else {
                Optional<Typer.Target> target = typer.unscoped(call);
                if (target.isEmpty()) {
                    problems.add(id, describe(call), Reasons.UNKNOWN_METHOD);
                } else if (target.get().appType() != null) {
                    edges.add(id, index.owner(target.get().appType()), Edge.CALLS);
                }
            }
        }
        for (ObjectCreationExpr creation : decl.findAll(ObjectCreationExpr.class)) {
            appType(creation.getType(), id).ifPresent(to -> edges.add(id, to, Edge.CALLS));
        }
        for (MethodReferenceExpr ref : decl.findAll(MethodReferenceExpr.class)) {
            Optional<JType> target;
            if (ref.getScope() instanceof TypeExpr t) {
                target = t.getType() instanceof ClassOrInterfaceType c && isVariableScope(c)
                        ? typer.variable(c.getNameAsString(), ref) : names.type(t.getType());
            } else {
                target = typer.typeOf(ref.getScope());
            }
            target.filter(JType::isApp).ifPresent(t -> edges.add(id, index.owner(t.name()), Edge.CALLS));
        }
        for (FieldAccessExpr access : decl.findAll(FieldAccessExpr.class)) {
            Optional<JType> scope = typer.typeOf(access.getScope());
            if (scope.isPresent() && scope.get().isApp()
                    && index.decl(scope.get().name() + "." + access.getNameAsString()).isEmpty()) {
                edges.add(id, index.owner(scope.get().name()), Edge.CALLS);
            }
        }
    }

    private static String describe(MethodCallExpr call) {
        String scope = call.getScope().map(Object::toString).filter(s -> s.length() <= 60).map(s -> s + ".")
                .orElse("");
        return scope + call.getNameAsString() + "(...)";
    }

    private void injection(TypeDeclaration<?> decl, String id, String role) {
        for (FieldDeclaration field : decl.getFields()) {
            if (hasInjectAnnotation(field)) {
                inject(field.getElementType(), id);
            }
        }
        List<ConstructorDeclaration> constructors = decl.getConstructors();
        boolean implicit = role != null && Roles.SPRING_MANAGED.contains(role) && constructors.size() == 1;
        for (ConstructorDeclaration constructor : constructors) {
            if (implicit || hasInjectAnnotation(constructor)) {
                injectParameters(constructor.getParameters(), id);
            }
        }
        for (MethodDeclaration method : decl.getMethods()) {
            if (hasInjectAnnotation(method)) {
                injectParameters(method.getParameters(), id);
            }
        }
    }

    private void injectParameters(NodeList<Parameter> parameters, String id) {
        parameters.forEach(p -> inject(p.getType(), id));
    }

    /** All app types in a type, type arguments included (List&lt;Foo&gt; gives Foo). */
    private void inject(Type type, String id) {
        for (ClassOrInterfaceType part : type.findAll(ClassOrInterfaceType.class)) {
            if (!isQualifierOfAnotherType(part)) {
                appOwner(part.getNameWithScope(), part).ifPresent(to -> edges.add(id, to, Edge.INJECTS));
            }
        }
    }

    private static boolean hasInjectAnnotation(NodeWithAnnotations<?> node) {
        return node.getAnnotations().stream().anyMatch(a -> INJECT_ANNOTATIONS.contains(a.getName().getIdentifier()));
    }

    /** Calls that choose their target at run time, such as {@code Class.forName} and {@code Method.invoke}. */
    private void reflection(TypeDeclaration<?> decl, String id) {
        for (MethodCallExpr call : decl.findAll(MethodCallExpr.class)) {
            String name = call.getNameAsString();
            if (!REFLECTION_METHODS.contains(name) || !mayBeReflection(call)) {
                continue;
            }
            String scope = call.getScope().map(Object::toString).orElse("");
            if (name.equals("forName")) {
                if (scope.equals("Class") || scope.equals("java.lang.Class")) {
                    problems.add(id, "Class.forName(...)", Reasons.REFLECTION);
                }
            } else if (name.equals("newProxyInstance")) {
                problems.add(id, "Proxy.newProxyInstance(...)", Reasons.REFLECTION);
            } else {
                problems.add(id, name + "(...)", Reasons.REFLECTION);
            }
        }
    }

    /**
     * False when the call is known to go elsewhere: to an app method, or to a type other than Class, Method,
     * Constructor, Field and Proxy. When the type of the object it is called on is not known, the name decides.
     */
    private boolean mayBeReflection(MethodCallExpr call) {
        if (call.getScope().isEmpty()) {
            return typer.unscoped(call).map(target -> target.appType() == null).orElse(true);
        }
        Optional<JType> receiver = typer.typeOf(call.getScope().get());
        if (receiver.isEmpty() || receiver.get().equals(JType.OTHER)) {
            return true;
        }
        JType r = receiver.get();
        return !r.app() && r.dims() == 0 && isReflectionType(r.name());
    }

    private static boolean isReflectionType(String name) {
        // A name without a package comes from a wildcard import, such as java.lang.reflect.*: compare simple names.
        return name.contains(".") ? REFLECTION_TYPES.contains(name)
                : REFLECTION_TYPES.stream().anyMatch(type -> type.endsWith("." + name));
    }
}
