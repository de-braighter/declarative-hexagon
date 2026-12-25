package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Pages;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The look and the parts of an application's own: a style, a logo, and custom elements that a page shows on an item.
 * Each is a file beside ui.yaml, which the page serves below own/. A member of the wrong form is left out, since the
 * schema of ui.yaml names it already.
 */
final class OwnFiles {
  /** Where the page serves the files of its own, below its start. */
  static final String FOLDER = "own/";
  /** The largest file of one's own, in bytes. */
  static final int MAX_BYTES = 1_048_576;
  private static final Map<String, String> TYPES = Map.of("css", "text/css; charset=utf-8",
      "js", "text/javascript; charset=utf-8", "svg", "image/svg+xml", "png", "image/png", "webp", "image/webp");
  private static final Pattern ELEMENT = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)+");
  /** The names with a hyphen that HTML keeps for itself, so no custom element may take them. */
  private static final Set<String> KEPT = Set.of("annotation-xml", "color-profile", "font-face", "font-face-src",
      "font-face-uri", "font-face-format", "font-face-name", "missing-glyph");

  private final Declarations declarations;
  private final List<String> problems;
  private final Map<String, Pages.File> files = new LinkedHashMap<>();

  OwnFiles(Declarations declarations, List<String> problems) {
    this.declarations = declarations;
    this.problems = problems;
  }

  /** The files that the page serves, by their path below own/. */
  Map<String, Pages.File> files() {
    return files;
  }

  /** Puts the look and the parts into the view, each only if ui.yaml names it. */
  void put(ObjectNode view, JsonNode differences) {
    JsonNode look = differences.path("look");
    if (look.isObject()) {
      ObjectNode shown = view.putObject("look");
      for (String member : List.of("style", "logo")) {
        String address = address("ui: look: " + member, look.path(member), member.equals("style") ? Set.of("css")
            : Set.of("svg", "png", "webp"));
        if (address != null) shown.put(member, address);
      }
    }
    JsonNode parts = differences.path("parts");
    if (!parts.isObject()) return;
    ArrayNode shown = view.putArray("parts");
    parts.fields().forEachRemaining(part -> {
      String where = "ui: parts: " + part.getKey();
      if (!ELEMENT.matcher(part.getKey()).matches()) return;
      if (KEPT.contains(part.getKey())) {
        problems.add(where + ": HTML keeps this name for itself");
        return;
      }
      String address = address(where, part.getValue(), Set.of("js"));
      if (address != null) shown.addObject().put("name", part.getKey()).put("script", address);
    });
  }

  /** The address of the file below the start of the page, or null if it cannot be served. */
  private String address(String where, JsonNode name, Set<String> endings) {
    if (!name.isTextual() || !BesideFile.NAME.matcher(name.asText()).matches()) return null;
    String ending = name.asText().substring(name.asText().lastIndexOf('.') + 1);
    if (!endings.contains(ending)) return null;
    byte[] content = BesideFile.read(declarations.ui(), where, name.asText(), MAX_BYTES, problems);
    if (content == null) return null;
    files.put(FOLDER + name.asText(), new Pages.File(TYPES.get(ending), content));
    return FOLDER + name.asText();
  }
}
