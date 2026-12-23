package ai.replatform.scan;

import ai.replatform.model.Edge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Counts links by (from, to, kind). Links from a type to itself are ignored. */
final class EdgeCounter {
    private final Map<String, Integer> counts = new TreeMap<>();

    void add(String from, String to, String kind) {
        if (!from.equals(to)) {
            counts.merge(from + "\u0000" + to + "\u0000" + kind, 1, Integer::sum);
        }
    }

    List<Edge> edges() {
        List<Edge> result = new ArrayList<>();
        counts.forEach((key, count) -> {
            String[] parts = key.split("\u0000");
            result.add(new Edge(parts[0], parts[1], parts[2], count));
        });
        return result;
    }
}
