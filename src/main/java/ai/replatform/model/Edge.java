package ai.replatform.model;

import java.util.List;

/**
 * A link from one app type to another.
 *
 * @param kind  one of {@link #KINDS}
 * @param count how many places in the source make this link
 */
public record Edge(String from, String to, String kind, int count) {

    /** Calls a method or constructor, or reads a field, of the other type. */
    public static final String CALLS = "calls";
    public static final String EXTENDS = "extends";
    public static final String IMPLEMENTS = "implements";
    /** Names the other type: field, parameter, return value, local variable, cast, annotation. */
    public static final String USES_TYPE = "uses-type";
    /** Receives an instance of the other type from the container (Spring, CDI, EJB). */
    public static final String INJECTS = "injects";

    public static final List<String> KINDS = List.of(CALLS, EXTENDS, IMPLEMENTS, USES_TYPE, INJECTS);
}
