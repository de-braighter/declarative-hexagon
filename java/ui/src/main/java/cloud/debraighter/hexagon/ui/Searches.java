package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SearchParameters;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Set;

/** The lists of the contract that ui.yaml may show somewhere else, and the values by which it narrows them. */
record Searches(Declarations declarations, List<String> problems) {
  private static final Set<String> PAGING = Set.of(SearchParameters.LIMIT, SearchParameters.OFFSET);

  /** The resource of a path if the contract offers a list of it, or null, which is a problem. */
  Resource listed(String where, String path) {
    Resource resource = declarations.resources().get(path);
    if (resource != null && resource.http() && resource.operations().contains(Operation.LIST)) return resource;
    problems.add(where + ": the contract has no list at " + path);
    return null;
  }

  /** The values of the search that the list knows; a choice takes only a value that the contract names. */
  ObjectNode chosen(String where, Resource resource, JsonNode own) {
    ObjectNode chosen = JsonNodeFactory.instance.objectNode();
    own.fields().forEachRemaining(value -> {
      if (value.getValue().isTextual() && isSearch(where, resource, value.getKey(), value.getValue().asText())) {
        chosen.put(value.getKey(), value.getValue().asText());
      }
    });
    return chosen;
  }

  /** Whether the list can be narrowed by this name. Its pages are no search. */
  boolean knows(String where, Resource resource, String name) {
    if (!PAGING.contains(name) && resource.parameters().containsKey(name)) return true;
    problems.add(where + ": " + resource.path() + " has no search by " + name);
    return false;
  }

  private boolean isSearch(String where, Resource resource, String name, String value) {
    if (!knows(where, resource, name)) return false;
    JsonNode values = resource.parameters().get(name).path("schema").path("enum");
    for (JsonNode known : values) if (known.isTextual() && known.asText().equals(value)) return true;
    if (!values.isArray()) return true;
    problems.add(where + ": " + name + " has no value '" + value + "'");
    return false;
  }
}
