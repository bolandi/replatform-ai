package ai.replatform.model;

/**
 * Something the scanner saw but could not follow. Reported instead of dropped.
 *
 * @param in     type, or file when the file did not parse, where it was found
 * @param symbol what could not be followed, as written in the source
 * @param reason short reason, for grouping
 */
public record Unresolved(String in, String symbol, String reason) {
}
