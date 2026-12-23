package ai.replatform.model;

import java.util.List;

/**
 * The content of {@code map.json}, written by {@code scan} and read by every later step.
 *
 * @param app        name of the scanned app
 * @param scannedAt  when the scan ran, ISO-8601
 * @param nodes      one per top-level type
 * @param edges      links between app types
 * @param unresolved what the scanner saw but could not follow
 */
public record AppMap(String app, String scannedAt, List<Node> nodes, List<Edge> edges, List<Unresolved> unresolved) {
}
