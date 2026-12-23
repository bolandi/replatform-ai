package ai.replatform.scan;

import ai.replatform.model.Unresolved;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Collects what the scan could not follow. Duplicates are dropped. */
final class Problems {
    private final Set<Unresolved> items = new LinkedHashSet<>();

    void add(String in, String symbol, String reason) {
        items.add(new Unresolved(in, symbol, reason));
    }

    List<Unresolved> list() {
        return new ArrayList<>(items);
    }
}
