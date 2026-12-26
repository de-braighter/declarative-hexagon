package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One view of an application, whatever it is made of. The first file speaks for the whole: its title, its words, its
 * look and its start page. Each part adds what is its own: the pages of its resources, its texts and its elements.
 */
final class WholeView {
  /** Where the page serves the files of an application's own, below its start. */
  private static final String OWN = "own";

  private final Map<String, Pages.File> ownFiles = new LinkedHashMap<>();
  private final List<String> problems;
  private ObjectNode view;
  private Words words;

  /** The paths of all resources that the outside reaches, and of the texts shown so far. An address shows one of them. */
  private final Set<String> addresses = new HashSet<>();

  private WholeView(List<String> problems) {
    this.problems = problems;
  }

  /** Draws every file as it reads by itself, and says what does not fit together. */
  static WholeView of(List<Pages.Placed> application, List<String> problems) throws IOException {
    WholeView whole = new WholeView(problems);
    application.forEach(placed -> placed.declarations().resources().values().stream().filter(Resource::http)
        .forEach(resource -> whole.addresses.add(placed.place() + resource.path())));
    for (Pages.Placed placed : application) whole.add(placed);
    return whole;
  }

  ObjectNode view() {
    return view;
  }

  /** The files of the application's own that the view names, by their path below the start of the page. */
  Map<String, Pages.File> ownFiles() {
    return ownFiles;
  }

  private void add(Pages.Placed placed) throws IOException {
    List<String> found = new ArrayList<>();
    JsonNode differences = UiPages.differences(placed.declarations(), found);
    boolean first = view == null;
    if (first) words = new Words(differences);
    // Two parts may bring files of the same name, so each has a folder of its own.
    OwnFiles own = new OwnFiles(placed.declarations(), first ? OWN + "/" : OWN + "-" + placed.name() + "/", found);
    View drawn = new View(placed, differences, words, own, found);
    if (first) view = drawn.draw();
    ObjectNode shown = first ? view : drawn.drawPart();
    shown.path("texts").forEach(text -> {
      String path = text.path("path").asText();
      if (!addresses.add(path)) found.add("ui: texts: " + path + ": the application has another page there");
    });
    if (!first) putPart(shown, own.files(), found);
    ownFiles.putAll(own.files());
    String where = placed.name().isEmpty() ? "" : "in part " + placed.name() + ": ";
    // A field that is also a search is looked at twice.
    found.stream().distinct().forEach(problem -> problems.add(where + problem));
  }

  /** Puts what a part adds beside what is there. */
  private void putPart(ObjectNode part, Map<String, Pages.File> files, List<String> found) {
    part.path("pages").forEach(view.withArray("pages")::add);
    if (!part.path("texts").isEmpty()) part.path("texts").forEach(view.withArray("texts")::add);
    for (JsonNode element : part.path("parts")) {
      JsonNode known = element(element.path("name").asText());
      if (known == null) {
        view.withArray("parts").add(element);
      } else if (!Arrays.equals(content(ownFiles, known), content(files, element))) {
        found.add("ui: parts: " + element.path("name").asText() + ": another part of the application has another element of this name");
      }
    }
  }

  /** The element of this name that the view has already, or null. A browser takes a name once, so two parts may share one. */
  private JsonNode element(String name) {
    for (JsonNode known : view.path("parts")) if (known.path("name").asText().equals(name)) return known;
    return null;
  }

  private static byte[] content(Map<String, Pages.File> files, JsonNode element) {
    return files.get(element.path("script").asText()).content();
  }
}
