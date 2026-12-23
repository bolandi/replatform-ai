package ai.replatform.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One top-level type of the app. Nested types count as part of their top-level type.
 *
 * @param id    fully qualified name
 * @param kind  class, interface, enum, record or annotation
 * @param pkg   package name, empty for the default package
 * @param lines lines of source, from the declaration to its closing brace
 * @param role  service, controller, repository, entity and so on, when declared; otherwise left out
 * @param file  source file, relative to the scanned folder
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Node(String id, String kind, @JsonProperty("package") String pkg, int lines, String role, String file) {
}
