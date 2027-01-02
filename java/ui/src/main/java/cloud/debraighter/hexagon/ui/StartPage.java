package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/**
 * The start page of ui.yaml: counts and lists of resources, each narrowed by values of its search. It names only a
 * list that the contract offers, a count only where the contract counts a total, and a search only that the list
 * knows. A member of the wrong form is left out, since the schema of ui.yaml names it already.
 */
final class StartPage {
  private static final String COUNT = "count";
  private static final String LIST = "list";

  private final Searches searches;
  private final String place;
  private final List<String> problems;

  /** @param place what stands before the paths of the resources */
  StartPage(Declarations declarations, String place, List<String> problems) {
    this.searches = new Searches(declarations, problems);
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
    Resource resource = searches.listed(where, path);
    if (resource == null) return null;
    if (kind.equals(COUNT) && !resource.countsTotal()) {
      problems.add(where + ": the contract counts no total of " + path);
      return null;
    }
    ObjectNode entry = JsonNodeFactory.instance.objectNode().put(kind, place + path);
    if (own.path("label").isTextual()) entry.put("label", own.path("label").asText());
    entry.set("where", searches.chosen(where, resource, own.path("where")));
    return entry;
  }
}
