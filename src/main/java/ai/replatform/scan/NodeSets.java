package ai.replatform.scan;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Sets of syntax tree nodes, compared by identity. JavaParser's equals and hashCode compare and hash a node's whole
 * subtree: slow on large classes, and two identical expressions in different places would count as one.
 */
final class NodeSets {

    private NodeSets() {
    }

    static <T> Set<T> create() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    static <T> Set<T> copyOf(Collection<T> items) {
        Set<T> copy = create();
        copy.addAll(items);
        return copy;
    }
}
