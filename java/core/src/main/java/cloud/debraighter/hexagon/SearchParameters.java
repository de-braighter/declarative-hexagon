package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the query parameters of a list operation mean by default. The names say it all, so the
 * contract needs no extensions:
 *
 * <ul>
 *   <li>the name of a property: only items with this value
 *   <li>q: only items with this text in any string property, ignoring case
 *   <li>sort: the property to sort by, descending with a leading minus
 *   <li>limit and offset: paging
 * </ul>
 */
public final class SearchParameters {
  public static final String TEXT = "q";
  public static final String SORT = "sort";
  public static final String LIMIT = "limit";
  public static final String OFFSET = "offset";

  private SearchParameters() {}

  /** Whether the name has a meaning of its own, so that it does not ask for a property. */
  static boolean isKnown(String name) {
    return Set.of(TEXT, SORT, LIMIT, OFFSET).contains(name);
  }

  /** Returns what is wrong with a parameter if only the default handles it, or null. */
  public static String problem(String name, ObjectNode schema, Map<String, ObjectNode> properties) {
    String type = schema.path("type").asText();
    boolean isProperty = properties.containsKey(name);
    if (isKnown(name)) {
      if (isProperty) return "is also the name of a property, so its meaning is unclear";
      return switch (name) {
        case TEXT -> !type.equals("string") ? "must be a string"
            : searchable(properties).isEmpty() ? "needs a string property to search in" : null;
        case SORT -> sortProblem(schema, properties);
        default -> type.equals("integer") ? null : "must be an integer";
      };
    }
    if (!isProperty) {
      return "is neither a property nor one of q, sort, limit and offset, so it needs a hook";
    }
    return Resource.type(properties.get(name)).equals(type) ? null : "must have the type of the property";
  }

  private static String sortProblem(ObjectNode schema, Map<String, ObjectNode> properties) {
    if (schema.path("enum").isEmpty()) return "must list the allowed values as enum";
    for (JsonNode value : schema.path("enum")) {
      if (!properties.containsKey(sortProperty(value.asText()))) {
        return "allows '" + value.asText() + "', which is not a property";
      }
      if (Nested.is(Resource.type(properties.get(sortProperty(value.asText()))))) {
        return "allows '" + value.asText() + "', which is a list or an object and has no order";
      }
    }
    return null;
  }

  public static String sortProperty(String value) {
    return value.startsWith("-") ? value.substring(1) : value;
  }

  public static List<String> searchable(Map<String, ObjectNode> properties) {
    return properties.keySet().stream()
        .filter(name -> !name.equals("id") && Resource.type(properties.get(name)).equals("string"))
        .toList();
  }
}
