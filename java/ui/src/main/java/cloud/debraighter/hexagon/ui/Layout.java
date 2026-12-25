package cloud.debraighter.hexagon.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How a page arranges what the contract gives: sections of the fields of an item, a tone for each value of a choice,
 * and a field that shows only while another holds one of some values. It decides nothing that the application decides.
 * A member of the wrong form is left out here, since the schema of ui.yaml names it already.
 */
final class Layout {
  /** The tones that a page knows, as the schema of ui.yaml lists them. */
  static final Set<String> TONES = Set.of("neutral", "info", "success", "warning", "danger");

  private final List<String> problems;

  Layout(List<String> problems) {
    this.problems = problems;
  }

  /** The sections of an item: each names fields of the page, which has none for the id, and no field stands in two. */
  void sections(String where, JsonNode own, Map<String, ObjectNode> properties, ObjectNode page) {
    if (!own.path("sections").isArray()) return;
    Set<String> placed = new HashSet<>();
    ArrayNode sections = page.putArray("sections");
    for (JsonNode section : own.path("sections")) {
      if (!section.isObject() || !section.path("title").isTextual() || !section.path("fields").isArray()) continue;
      ObjectNode shown = sections.addObject().put("title", section.path("title").asText());
      ArrayNode names = shown.putArray("fields");
      for (JsonNode name : section.path("fields")) {
        if (!name.isTextual()) continue;
        String text = name.asText();
        if (text.equals("id") || !properties.containsKey(text)) problems.add(where + ": sections: '" + text + "' is no field of the page");
        else if (!placed.add(text)) problems.add(where + ": sections: '" + text + "' stands in more than one section");
        names.add(text);
      }
    }
  }

  /** A tone for each value of a choice. Only a value that the contract names may have one. */
  void tones(String where, ObjectNode property, JsonNode own, ObjectNode field) {
    if (!own.path("tones").isObject()) return;
    if (!property.path("enum").isArray()) {
      problems.add(where + ": tones: only a choice has tones");
      return;
    }
    ObjectNode tones = field.putObject("tones");
    own.path("tones").properties().forEach(entry -> {
      if (!isValue(property, entry.getKey())) problems.add(where + ": tones: the contract has no value '" + entry.getKey() + "'");
      if (entry.getValue().isTextual() && TONES.contains(entry.getValue().asText())) tones.set(entry.getKey(), entry.getValue());
    });
  }

  /**
   * The field shows while another choice of the same item holds one of the values.
   * @param properties the properties of the item, or null where a field cannot hang on another
   */
  void when(String where, String name, JsonNode own, Map<String, ObjectNode> properties, ObjectNode field) {
    if (!own.path("when").isObject()) return;
    if (properties == null) {
      problems.add(where + ": when: only a field of an item shows when");
      return;
    }
    ObjectNode when = field.putObject("when");
    own.path("when").properties().stream().filter(entry -> entry.getValue().isArray()).forEach(entry -> {
      String other = entry.getKey();
      ObjectNode choice = properties.get(other);
      if (other.equals(name)) problems.add(where + ": when: a field cannot hang on itself");
      else if (choice == null) problems.add(where + ": when: the contract has no property '" + other + "'");
      else if (!choice.path("enum").isArray()) problems.add(where + ": when: '" + other + "' is no choice");
      ArrayNode values = when.putArray(other);
      for (JsonNode value : entry.getValue()) {
        if (!value.isTextual()) continue;
        if (choice != null && choice.path("enum").isArray() && !isValue(choice, value.asText())) {
          problems.add(where + ": when: the contract has no value '" + value.asText() + "' of '" + other + "'");
        }
        values.add(value);
      }
    });
  }

  private static boolean isValue(JsonNode property, String text) {
    for (JsonNode value : property.path("enum")) {
      if (value.isTextual() && value.asText().equals(text)) return true;
    }
    return false;
  }
}
