package ai.replatform.scan;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.ArrayAccessExpr;
import com.github.javaparser.ast.expr.ArrayCreationExpr;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.CastExpr;
import com.github.javaparser.ast.expr.ConditionalExpr;
import com.github.javaparser.ast.expr.EnclosedExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.expr.SuperExpr;
import com.github.javaparser.ast.expr.TextBlockLiteralExpr;
import com.github.javaparser.ast.expr.ThisExpr;
import com.github.javaparser.ast.expr.TypePatternExpr;
import com.github.javaparser.ast.expr.VariableDeclarationExpr;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.CatchClause;
import com.github.javaparser.ast.stmt.ExpressionStmt;
import com.github.javaparser.ast.stmt.ForEachStmt;
import com.github.javaparser.ast.stmt.ForStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.stmt.SwitchEntry;
import com.github.javaparser.ast.stmt.TryStmt;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.ReferenceType;
import com.github.javaparser.ast.type.UnionType;
import com.github.javaparser.ast.type.UnknownType;
import com.github.javaparser.ast.type.VarType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Works out the type of an expression from declarations in the source: local variables, parameters, fields and
 * method return types of app types, plus the element type of common collections, streams and Optional.
 * Empty means "could not tell"; {@link JType#OTHER} means "not an app type".
 */
final class Typer {

    /** Library methods that return the element type of a one-argument generic receiver, such as List&lt;E&gt;.get. */
    private static final Set<String> ELEMENT = Set.of(
            "get", "next", "previous", "orElse", "orElseGet", "orElseThrow", "getFirst", "getLast", "removeFirst",
            "removeLast", "poll", "pollFirst", "pollLast", "pop", "element", "first", "last", "floor", "ceiling",
            "higher", "lower", "nextElement", "join");
    /** Library methods that return the same generic type as the receiver, such as Stream&lt;E&gt;.filter. */
    private static final Set<String> SAME = Set.of(
            "filter", "sorted", "distinct", "limit", "skip", "peek", "subList", "takeWhile", "dropWhile",
            "descendingSet", "headSet", "tailSet", "subSet", "reversed", "or");
    /** Methods of a two-argument receiver, such as Map&lt;K, V&gt;, that return the value type. */
    private static final Set<String> VALUE = Set.of(
            "get", "getOrDefault", "remove", "put", "putIfAbsent", "computeIfAbsent", "computeIfPresent", "compute",
            "merge", "replace", "getValue", "setValue");
    /** Methods whose lambda gets the elements of a one-argument receiver, such as List&lt;E&gt;.forEach(e -&gt; ...). */
    private static final Set<String> ELEMENT_LAMBDA = Set.of(
            "forEach", "forEachOrdered", "forEachRemaining", "removeIf", "filter", "anyMatch", "allMatch",
            "noneMatch", "ifPresent", "ifPresentOrElse", "peek", "map", "flatMap", "mapToInt", "mapToLong",
            "mapToDouble", "mapToObj", "takeWhile", "dropWhile", "sorted", "sort", "max", "min", "replaceAll",
            "reduce", "collect");
    private static final Set<String> OBJECT_METHODS = Set.of(
            "toString", "equals", "hashCode", "getClass", "clone", "finalize", "notify", "notifyAll", "wait");

    private final Names names;
    private final TypeIndex index;
    private final Set<Node> inProgress = NodeSets.create();
    /** Pattern variables of each method or type, found once: looked up for every name that is not a local. */
    private final Map<Node, List<TypePatternExpr>> patterns = new IdentityHashMap<>();

    Typer(Names names) {
        this.names = names;
        this.index = names.index();
    }

    Optional<JType> typeOf(Expression e) {
        if (!inProgress.add(e)) {
            return Optional.empty();
        }
        try {
            return compute(e);
        } finally {
            inProgress.remove(e);
        }
    }

    private Optional<JType> compute(Expression e) {
        if (e instanceof NameExpr n) {
            return variable(n.getNameAsString(), n).or(() -> typeName(n.getNameAsString(), n));
        }
        if (e instanceof ThisExpr t) {
            return t.getTypeName().map(name -> typeName(name.asString(), t)).orElseGet(() -> enclosingType(t));
        }
        if (e instanceof SuperExpr s) {
            return enclosingDecl(s).flatMap(d -> Names.supertypes(d).stream().findFirst()).flatMap(names::type)
                    .or(() -> Optional.of(JType.OTHER));
        }
        if (e instanceof FieldAccessExpr f) {
            return fieldAccess(f);
        }
        if (e instanceof MethodCallExpr c) {
            return call(c);
        }
        if (e instanceof ObjectCreationExpr o) {
            return names.type(o.getType());
        }
        if (e instanceof CastExpr c) {
            return names.type(c.getType());
        }
        if (e instanceof EnclosedExpr en) {
            return typeOf(en.getInner());
        }
        if (e instanceof ArrayAccessExpr a) {
            return typeOf(a.getName()).map(t -> t.dims() > 0 ? t.withDims(t.dims() - 1) : JType.OTHER);
        }
        if (e instanceof ArrayCreationExpr a) {
            return names.type(a.getElementType()).map(t -> t.withDims(a.getLevels().size()));
        }
        if (e instanceof ConditionalExpr c) {
            return typeOf(c.getThenExpr()).or(() -> typeOf(c.getElseExpr()));
        }
        if (e instanceof AssignExpr a) {
            return typeOf(a.getTarget());
        }
        if (e instanceof StringLiteralExpr || e instanceof TextBlockLiteralExpr) {
            return Optional.of(JType.other("java.lang.String"));
        }
        // Literals, operators, lambdas and the rest: never an app type.
        return Optional.of(JType.OTHER);
    }

    /** A name used as a type in an expression, as in {@code Foo.bar()} or {@code Foo.CONSTANT}. */
    private Optional<JType> typeName(String name, Node context) {
        Names.Resolved r = names.resolve(name, context);
        return switch (r.kind()) {
            case APP -> Optional.of(JType.app(r.name(), List.of()).asStatic());
            case LIBRARY -> Optional.of(JType.other(r.name()).asStatic());
            default -> Optional.empty();
        };
    }

    private Optional<JType> enclosingType(Node node) {
        for (Node n = node.getParentNode().orElse(null); n != null; n = n.getParentNode().orElse(null)) {
            if (n instanceof ObjectCreationExpr o && o.getAnonymousClassBody().isPresent()) {
                return names.type(o.getType());
            }
            if (n instanceof TypeDeclaration<?> d) {
                String name = index.nameOf(d);
                return Optional.of(name == null ? JType.OTHER : JType.app(name, List.of()));
            }
        }
        return Optional.empty();
    }

    private static Optional<TypeDeclaration<?>> enclosingDecl(Node node) {
        for (Node n = node.getParentNode().orElse(null); n != null; n = n.getParentNode().orElse(null)) {
            if (n instanceof TypeDeclaration<?> d) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }

    // ---- variables -------------------------------------------------------------------------------------------

    /** The declared type of a variable, parameter or field named {@code name} visible at {@code use}. */
    Optional<JType> variable(String name, Node use) {
        Node child = use;
        for (Node n = use.getParentNode().orElse(null); n != null; child = n, n = n.getParentNode().orElse(null)) {
            Optional<Optional<JType>> found = declaredIn(n, child, name);
            if (found.isPresent()) {
                return found.get();
            }
        }
        return patternVariable(name, use);
    }

    /** Outer empty: not declared here. Inner empty: declared here, type unknown. */
    private Optional<Optional<JType>> declaredIn(Node n, Node child, String name) {
        if (n instanceof BlockStmt b) {
            return inStatements(b.getStatements(), child, name);
        }
        if (n instanceof SwitchEntry s) {
            return inStatements(s.getStatements(), child, name);
        }
        if (n instanceof CallableDeclaration<?> c) {
            return parameter(c.getParameters(), name);
        }
        if (n instanceof LambdaExpr l) {
            for (int i = 0; i < l.getParameters().size(); i++) {
                Parameter p = l.getParameters().get(i);
                if (p.getNameAsString().equals(name)) {
                    return Optional.of(p.getType() instanceof UnknownType || p.getType() instanceof VarType ? lambdaParameter(l, i) : names.type(p.getType()));
                }
            }
            return Optional.empty();
        }
        if (n instanceof CatchClause c) {
            Parameter p = c.getParameter();
            if (!p.getNameAsString().equals(name)) {
                return Optional.empty();
            }
            return Optional.of(p.getType() instanceof UnionType u
                    ? commonSuperclass(u.getElements()) : names.type(p.getType()));
        }
        if (n instanceof ForStmt f) {
            for (Expression init : f.getInitialization()) {
                if (init instanceof VariableDeclarationExpr v) {
                    Optional<Optional<JType>> found = declarator(v.getVariables(), name);
                    if (found.isPresent()) {
                        return found;
                    }
                }
            }
            return Optional.empty();
        }
        if (n instanceof ForEachStmt f) {
            for (VariableDeclarator v : f.getVariable().getVariables()) {
                if (v.getNameAsString().equals(name)) {
                    return Optional.of(v.getType() instanceof VarType
                            ? typeOf(f.getIterable()).flatMap(Typer::elementOf) : names.type(v.getType()));
                }
            }
            return Optional.empty();
        }
        if (n instanceof TryStmt t) {
            for (Expression r : t.getResources()) {
                if (r instanceof VariableDeclarationExpr v) {
                    Optional<Optional<JType>> found = declarator(v.getVariables(), name);
                    if (found.isPresent()) {
                        return found;
                    }
                }
            }
            return Optional.empty();
        }
        if (n instanceof ObjectCreationExpr o && o.getAnonymousClassBody().isPresent()
                && o.getAnonymousClassBody().get().stream().anyMatch(member -> member == child)) {
            return anonymousField(o, name);
        }
        if (n instanceof TypeDeclaration<?> d) {
            String typeName = index.nameOf(d);
            if (typeName != null) {
                Optional<JType> field = field(typeName, name);
                if (field != null) {
                    return Optional.of(field);
                }
            }
        }
        return Optional.empty();
    }

    /** A field declared in the body of an anonymous class, or inherited from the app type it extends. */
    private Optional<Optional<JType>> anonymousField(ObjectCreationExpr creation, String name) {
        for (BodyDeclaration<?> member : creation.getAnonymousClassBody().get()) {
            if (member instanceof FieldDeclaration f) {
                Optional<Optional<JType>> found = declarator(f.getVariables(), name);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        Optional<JType> created = names.type(creation.getType());
        if (created.isPresent() && created.get().isApp()) {
            Optional<JType> field = field(created.get().name(), name);
            if (field != null) {
                return Optional.of(field);
            }
        }
        return Optional.empty();
    }

    private Optional<Optional<JType>> inStatements(NodeList<Statement> statements, Node child, String name) {
        for (Statement s : statements) {
            if (s == child) {
                break;
            }
            if (s instanceof ExpressionStmt es && es.getExpression() instanceof VariableDeclarationExpr v) {
                Optional<Optional<JType>> found = declarator(v.getVariables(), name);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }

    private Optional<Optional<JType>> declarator(NodeList<VariableDeclarator> variables, String name) {
        for (VariableDeclarator v : variables) {
            if (v.getNameAsString().equals(name)) {
                return Optional.of(declaredType(v));
            }
        }
        return Optional.empty();
    }

    private Optional<JType> declaredType(VariableDeclarator v) {
        if (v.getType() instanceof VarType) {
            return v.getInitializer().flatMap(this::typeOf);
        }
        return names.type(v.getType());
    }

    private Optional<Optional<JType>> parameter(NodeList<Parameter> parameters, String name) {
        for (Parameter p : parameters) {
            if (p.getNameAsString().equals(name)) {
                Optional<JType> type = names.type(p.getType());
                return Optional.of(p.isVarArgs() ? type.map(t -> t.withDims(t.dims() + 1)) : type);
            }
        }
        return Optional.empty();
    }

    /** True when a variable, parameter or field named {@code name} is visible at {@code use}. */
    boolean declares(String name, Node use) {
        Node child = use;
        for (Node n = use.getParentNode().orElse(null); n != null; child = n, n = n.getParentNode().orElse(null)) {
            if (declaredIn(n, child, name).isPresent()) {
                return true;
            }
        }
        return patternVariable(name, use).isPresent();
    }

    /**
     * The type of a multi-catch parameter, {@code catch (A | B e)}: the closest app class that every alternative
     * extends, or not an app type when they meet only in a library class such as Exception.
     */
    private Optional<JType> commonSuperclass(NodeList<ReferenceType> alternatives) {
        List<List<String>> chains = new ArrayList<>();
        for (ReferenceType alternative : alternatives) {
            Optional<JType> t = names.type(alternative);
            if (t.isEmpty()) {
                return Optional.empty();
            }
            if (!t.get().isApp()) {
                return Optional.of(JType.OTHER);
            }
            chains.add(superclasses(t.get().name()));
        }
        for (String candidate : chains.get(0)) {
            if (chains.stream().allMatch(chain -> chain.contains(candidate))) {
                return Optional.of(JType.app(candidate, List.of()));
            }
        }
        return Optional.of(JType.OTHER);
    }

    /** An app class and the app classes it extends, closest first. */
    private List<String> superclasses(String start) {
        List<String> chain = new ArrayList<>();
        for (String name = start; name != null && !chain.contains(name); ) {
            chain.add(name);
            String next = null;
            if (index.decl(name).orElse(null) instanceof ClassOrInterfaceDeclaration c && !c.getExtendedTypes().isEmpty()) {
                next = names.type(c.getExtendedTypes().get(0)).filter(JType::isApp).map(JType::name).orElse(null);
            }
            name = next;
        }
        return chain;
    }

    /** {@code x instanceof Foo f}: f is visible in the code that follows. Looked up in the whole method. */
    private Optional<JType> patternVariable(String name, Node use) {
        Node root = use;
        for (Node n = use; n != null; n = n.getParentNode().orElse(null)) {
            if (n instanceof CallableDeclaration<?> || n instanceof TypeDeclaration<?>) {
                root = n;
                break;
            }
        }
        return patterns.computeIfAbsent(root, r -> r.findAll(TypePatternExpr.class)).stream()
                .filter(p -> p.getNameAsString().equals(name))
                .findFirst()
                .flatMap(p -> names.type(p.getType()));
    }

    /** The type of an untyped lambda parameter, from the collection, stream or Optional the lambda is applied to. */
    private Optional<JType> lambdaParameter(LambdaExpr lambda, int position) {
        if (!(lambda.getParentNode().orElse(null) instanceof MethodCallExpr call) || call.getScope().isEmpty()) {
            return Optional.empty();
        }
        String method = call.getNameAsString();
        Optional<JType> receiver = typeOf(call.getScope().get());
        if (receiver.isEmpty()) {
            return Optional.empty();
        }
        JType r = receiver.get();
        if (r.app() || r.staticRef()) {
            return Optional.empty();
        }
        if (r.args().size() == 1 && ELEMENT_LAMBDA.contains(method)) {
            return Optional.of(r.arg(0));
        }
        if (r.args().size() == 2 && (method.equals("forEach") || method.equals("replaceAll"))) {
            return Optional.ofNullable(r.arg(position));
        }
        return Optional.of(JType.OTHER);
    }

    /** Element type of something iterated over: an array, or a one-argument collection type. */
    static Optional<JType> elementOf(JType t) {
        if (t.dims() > 0) {
            return Optional.of(t.withDims(t.dims() - 1));
        }
        if (!t.app() && t.args().size() == 1) {
            return Optional.of(t.arg(0));
        }
        return t.app() ? Optional.empty() : Optional.of(JType.OTHER);
    }

    // ---- members ---------------------------------------------------------------------------------------------

    /** Type of field {@code name} in app type {@code owner} or its app supertypes; null when there is none. */
    Optional<JType> field(String owner, String name) {
        return field(owner, name, new HashSet<>());
    }

    private Optional<JType> field(String owner, String name, Set<String> visited) {
        TypeDeclaration<?> d = index.decl(owner).orElse(null);
        if (d == null || !visited.add(owner)) {
            return null;
        }
        for (FieldDeclaration f : d.getFields()) {
            for (VariableDeclarator v : f.getVariables()) {
                if (v.getNameAsString().equals(name)) {
                    return names.type(v.getType());
                }
            }
        }
        if (d instanceof EnumDeclaration en
                && en.getEntries().stream().anyMatch(c -> c.getNameAsString().equals(name))) {
            return Optional.of(JType.app(owner, List.of()));
        }
        if (d instanceof RecordDeclaration r) {
            for (Parameter p : r.getParameters()) {
                if (p.getNameAsString().equals(name)) {
                    return names.type(p.getType());
                }
            }
        }
        for (ClassOrInterfaceType sup : Names.supertypes(d)) {
            Optional<JType> t = names.type(sup);
            if (t.isPresent() && t.get().app()) {
                Optional<JType> found = field(t.get().name(), name, visited);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Return type of method {@code name} with {@code argCount} arguments in app type {@code owner} or its app
     * supertypes. Null when no such method is declared there.
     */
    Optional<JType> method(String owner, String name, int argCount) {
        return method(owner, name, argCount, new HashSet<>());
    }

    private Optional<JType> method(String owner, String name, int argCount, Set<String> visited) {
        TypeDeclaration<?> d = index.decl(owner).orElse(null);
        if (d == null || !visited.add(owner)) {
            return null;
        }
        MethodDeclaration best = null;
        for (MethodDeclaration m : d.getMethodsByName(name)) {
            int params = m.getParameters().size();
            boolean varargs = params > 0 && m.getParameter(params - 1).isVarArgs();
            if (params == argCount || (varargs && argCount >= params - 1)) {
                best = m;
                break;
            }
            if (best == null) {
                best = m;
            }
        }
        if (best != null) {
            return names.type(best.getType());
        }
        if (d instanceof RecordDeclaration r && argCount == 0) {
            for (Parameter p : r.getParameters()) {
                if (p.getNameAsString().equals(name)) {
                    return names.type(p.getType());
                }
            }
        }
        if (d instanceof EnumDeclaration) {
            if (name.equals("values")) {
                return Optional.of(JType.app(owner, List.of()).withDims(1));
            }
            if (name.equals("valueOf")) {
                return Optional.of(JType.app(owner, List.of()));
            }
            if (name.equals("name") || name.equals("ordinal") || name.equals("compareTo")) {
                return Optional.of(JType.OTHER);
            }
        }
        boolean librarySupertype = false;
        for (ClassOrInterfaceType sup : Names.supertypes(d)) {
            Optional<JType> t = names.type(sup);
            if (t.isPresent() && t.get().app()) {
                Optional<JType> found = method(t.get().name(), name, argCount, visited);
                if (found != null) {
                    return found;
                }
            } else {
                librarySupertype = true;
            }
        }
        return librarySupertype || OBJECT_METHODS.contains(name) ? Optional.of(JType.OTHER) : null;
    }

    // ---- expressions -----------------------------------------------------------------------------------------

    private Optional<JType> fieldAccess(FieldAccessExpr f) {
        String name = f.getNameAsString();
        Optional<JType> scope = typeOf(f.getScope());
        if (scope.isEmpty()) {
            // A qualified name such as org.example.Foo, written in an expression.
            String written = f.toString();
            if (index.decl(written).isPresent()) {
                return Optional.of(JType.app(written, List.of()).asStatic());
            }
            boolean qualifiedName = written.matches("[a-z_][\\w]*(\\.[a-z_][\\w]*)*\\.[A-Z][\\w]*");
            return qualifiedName && !index.inAppPackage(written)
                    ? Optional.of(JType.other(written).asStatic())
                    : Optional.empty();
        }
        JType s = scope.get();
        if (s.dims() > 0) {
            return Optional.of(JType.OTHER);
        }
        if (!s.app()) {
            return Optional.of(JType.OTHER);
        }
        if (s.staticRef() && index.decl(s.name() + "." + name).isPresent()) {
            return Optional.of(JType.app(s.name() + "." + name, List.of()).asStatic());
        }
        Optional<JType> field = field(s.name(), name);
        return field != null ? field : Optional.of(JType.OTHER);
    }

    private Optional<JType> call(MethodCallExpr c) {
        String name = c.getNameAsString();
        int args = c.getArguments().size();
        if (c.getScope().isEmpty()) {
            return unscoped(c).flatMap(Target::returnType);
        }
        Optional<JType> scope = typeOf(c.getScope().get());
        if (scope.isEmpty()) {
            return Optional.empty();
        }
        JType r = scope.get();
        if (r.app() && r.dims() == 0) {
            Optional<JType> ret = method(r.name(), name, args);
            return ret != null ? ret : Optional.empty();
        }
        return Optional.of(libraryReturn(r, c));
    }

    private JType libraryReturn(JType r, MethodCallExpr c) {
        String name = c.getNameAsString();
        if (r.dims() > 0) {
            return name.equals("clone") ? r : JType.OTHER;
        }
        if (r.staticRef()) {
            boolean factory = name.equals("of") || name.equals("ofNullable") || name.equals("asList")
                    || name.equals("singletonList") || name.equals("singleton");
            if (factory && !c.getArguments().isEmpty()) {
                JType element = typeOf(c.getArgument(0)).orElse(JType.OTHER);
                return JType.other(r.name(), List.of(element));
            }
            return JType.OTHER;
        }
        if (r.args().size() == 1) {
            JType e = r.arg(0);
            if (ELEMENT.contains(name)) {
                return e;
            }
            if (SAME.contains(name)) {
                return r;
            }
            return switch (name) {
                case "stream", "parallelStream" -> JType.other("java.util.stream.Stream", List.of(e));
                case "iterator", "listIterator" -> JType.other("java.util.Iterator", List.of(e));
                case "findFirst", "findAny", "max", "min" -> JType.other("java.util.Optional", List.of(e));
                case "toList" -> JType.other("java.util.List", List.of(e));
                case "toArray" -> e.withDims(e.dims() + 1);
                default -> JType.OTHER;
            };
        }
        if (r.args().size() == 2) {
            return switch (name) {
                case "getKey" -> r.arg(0);
                case "values" -> JType.other("java.util.Collection", List.of(r.arg(1)));
                case "keySet" -> JType.other("java.util.Set", List.of(r.arg(0)));
                case "entrySet" -> JType.other("java.util.Set", List.of(JType.other("java.util.Map.Entry", r.args())));
                default -> VALUE.contains(name) ? r.arg(1) : JType.OTHER;
            };
        }
        return JType.OTHER;
    }

    /** Where a call without a receiver goes: the app type that declares it, or not an app type. */
    record Target(String appType, Optional<JType> returnType) {
    }

    /**
     * Finds the method a call without a receiver refers to: in the enclosing types (and their app supertypes),
     * then in static imports. Empty when it cannot be found and nothing suggests it comes from a library.
     */
    Optional<Target> unscoped(MethodCallExpr c) {
        String name = c.getNameAsString();
        int args = c.getArguments().size();
        boolean maybeLibrary = false;
        for (Node n = c.getParentNode().orElse(null); n != null; n = n.getParentNode().orElse(null)) {
            if (n instanceof ObjectCreationExpr o && o.getAnonymousClassBody().isPresent()) {
                boolean declaredInBody = o.getAnonymousClassBody().get().stream()
                        .anyMatch(m -> m instanceof MethodDeclaration md && md.getNameAsString().equals(name));
                if (declaredInBody) {
                    return Optional.of(new Target(null, Optional.of(JType.OTHER)));
                }
                Optional<JType> created = names.type(o.getType());
                if (created.isPresent() && created.get().app()) {
                    Optional<JType> ret = method(created.get().name(), name, args);
                    if (ret != null) {
                        return Optional.of(new Target(created.get().name(), ret));
                    }
                } else {
                    maybeLibrary = true;
                }
            }
            if (n instanceof TypeDeclaration<?> d) {
                String typeName = index.nameOf(d);
                if (typeName == null) {
                    maybeLibrary = true;
                    continue;
                }
                Optional<JType> ret = method(typeName, name, args);
                if (ret != null) {
                    return Optional.of(new Target(declaringType(typeName, name, args), ret));
                }
            }
        }
        Optional<CompilationUnit> cu = c.findCompilationUnit();
        if (cu.isPresent()) {
            for (ImportDeclaration imp : cu.get().getImports()) {
                if (!imp.isStatic()) {
                    continue;
                }
                String owner = imp.isAsterisk() ? imp.getNameAsString()
                        : imp.getName().getQualifier().map(q -> q.asString()).orElse("");
                if (!imp.isAsterisk() && !imp.getName().getIdentifier().equals(name)) {
                    continue;
                }
                if (index.decl(owner).isPresent()) {
                    Optional<JType> ret = method(owner, name, args);
                    if (ret != null) {
                        return Optional.of(new Target(owner, ret));
                    }
                } else {
                    maybeLibrary = true;
                }
            }
        }
        return maybeLibrary ? Optional.of(new Target(null, Optional.of(JType.OTHER))) : Optional.empty();
    }

    /** The app type in {@code start}'s supertype chain that declares the method; {@code start} if not found. */
    private String declaringType(String start, String name, int args) {
        TypeDeclaration<?> d = index.decl(start).orElse(null);
        if (d == null || !d.getMethodsByName(name).isEmpty()) {
            return start;
        }
        for (ClassOrInterfaceType sup : Names.supertypes(d)) {
            Optional<JType> t = names.type(sup);
            if (t.isPresent() && t.get().app() && method(t.get().name(), name, args) != null) {
                return declaringType(t.get().name(), name, args);
            }
        }
        return start;
    }
}
