package ai.replatform.scan;

import java.util.List;

/**
 * The type of an expression, as far as the scanner can tell.
 *
 * @param name      qualified name for app types; for others, the best name known ("?" when not known)
 * @param args      type arguments, as written (List&lt;Item&gt; has one: Item)
 * @param app       declared in the app
 * @param dims      array dimensions
 * @param staticRef the expression names the type itself, as in {@code Foo.bar()}, not an instance
 */
record JType(String name, List<JType> args, boolean app, int dims, boolean staticRef) {

    static final JType OTHER = other("?");

    static JType app(String name, List<JType> args) {
        return new JType(name, args, true, 0, false);
    }

    static JType other(String name) {
        return new JType(name, List.of(), false, 0, false);
    }

    static JType other(String name, List<JType> args) {
        return new JType(name, args, false, 0, false);
    }

    JType withDims(int dims) {
        return new JType(name, args, app, dims, staticRef);
    }

    JType asStatic() {
        return new JType(name, args, app, dims, true);
    }

    /** An app type itself, not an array of it. */
    boolean isApp() {
        return app && dims == 0;
    }

    JType arg(int i) {
        return i < args.size() ? args.get(i) : null;
    }
}
