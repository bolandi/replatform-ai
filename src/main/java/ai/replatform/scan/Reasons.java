package ai.replatform.scan;

/** Values for {@code Unresolved.reason}. */
final class Reasons {
    /** The file did not parse. */
    static final String PARSE_ERROR = "parse-error";
    /** Two files declare the same type; the second is skipped. */
    static final String DUPLICATE_TYPE = "duplicate-type";
    /** A type name that matches no app type, import or java.lang type. */
    static final String UNKNOWN_TYPE = "unknown-type";
    /** A type name that may come from a wildcard import of a library; not checked. */
    static final String WILDCARD_IMPORT = "wildcard-import";
    /** A call on something whose type could not be worked out, so the target type is not known. */
    static final String UNKNOWN_RECEIVER = "unknown-receiver";
    /** A call without a receiver that matches no method of the type, its outer types or static imports. */
    static final String UNKNOWN_METHOD = "unknown-method";
    /** Class.forName, Method.invoke and similar: the target is chosen at run time. */
    static final String REFLECTION = "reflection";

    private Reasons() {
    }
}
