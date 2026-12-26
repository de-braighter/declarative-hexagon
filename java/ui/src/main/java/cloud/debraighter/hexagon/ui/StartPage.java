package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SearchParameters;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Set;

/**
 * The start page of ui.yaml: counts and lists of resources, each narrowed by values of its search. It names only a
 * list that the contract offers, a count only where the contract counts a total, and a search only that the list
 * knows. A member of the wrong form is left out, since the schema of ui.yaml names it already.
 */
final class StartPage {
  private static final Set<String> PAGING = Set.of(SearchParameters.LIMIT, SearchParameters.OFFSET);
  private static final String COUNT = "count";
  private static final String LIST = "list";

  private final Declarations declarations;
  private final String place;
  private final List<String> problems;

  /** @param place what stands before the paths of the resources */
  StartPage(Declarations declarations, String place, List<String> problems) {
    this.declarations = declarations;
    this.place = place;
    this.problems = problems;
  }

  /** Puts the start page into the view, if ui.yaml names one. */
  void put(ObjectNode view, JsonNode differences, Words words) {
    JsonNode start = differences.path("start");
    if (!start.isObject()) return;
    ObjectNode shown = view.putObject("start");
    shown.put("title", start.path("title").isTextual() ? start.path("title").asText() : words.of("Start"));
    ArrayNode show = shown.putArray("show");
    JsonNode own = start.path("show");
    for (int at = 0; at < own.size() && own.isArray(); at++) {
      ObjectNode entry = entry("ui: start: show[" + at + "]", own.get(at));
      if (entry != null) show.add(entry);
    }
  }

  private ObjectNode entry(String where, JsonNode own) {
    if (!own.isObject()) return null;
    if (own.has(COUNT) == own.has(LIST)) {
      problems.add(where + ": names either count or list");
      return null;
    }
    String kind = own.has(COUNT) ? COUNT : LIST;
    if (!own.path(kind).isTextual()) return null;
    String path = own.path(kind).asText();
    Resource resource = declarations.resources().get(path);
    if (resource == null || !resource.http() || !resource.operations().contains(Operation.LIST)) {
      problems.add(where + ": the contract has no list at " + path);
      return null;
    }
    if (kind.equals(COUNT) && !resource.countsTotal()) {
      problems.add(where + ": the contract counts no total of " + path);
      return null;
    }
    ObjectNode entry = JsonNodeFactory.instance.objectNode().put(kind, place + path);
    if (own.path("label").isTextual()) entry.put("label", own.path("label").asText());
    ObjectNode chosen = entry.putObject("where");
    own.path("where").fields().forEachRemaining(value -> {
      if (value.getValue().isTextual() && isSearch(where, resource, value.getKey(), value.getValue().asText())) {
        chosen.put(value.getKey(), value.getValue().asText());
      }
    });
    return entry;
  }

  private boolean isSearch(String where, Resource resource, String name, String value) {
    JsonNode parameter = PAGING.contains(name) ? null : resource.parameters().get(name);
    if (parameter == null) {
      problems.add(where + ": " + resource.path() + " has no search by " + name);
      return false;
    }
    JsonNode values = parameter.path("schema").path("enum");
    for (JsonNode known : values) if (known.isTextual() && known.asText().equals(value)) return true;
    if (!values.isArray()) return true;
    problems.add(where + ": " + name + " has no value '" + value + "'");
    return false;
  }
}
