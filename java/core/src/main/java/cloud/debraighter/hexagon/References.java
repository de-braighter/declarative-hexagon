package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Puts what a contract borrows from another file in its place. A thing that two applications share, an item
 * or a single property, is then described once, and the application that refers to it says that it means the
 * same thing. Everything after this step reads one document and needs to know nothing about files.
 */
final class References {
  /** Reads a file of contracts. */
  interface Source {
    JsonNode read(Path file) throws IOException;
  }

  private final Path home;
  private final boolean keepOwn;
  private final Source source;
  private final List<String> problems;
  private final Map<Path, JsonNode> files = new HashMap<>();
  private final Deque<String> around = new ArrayDeque<>();
  private JsonNode document;

  private References(Path home, boolean keepOwn, Source source, List<String> problems) {
    this.home = home;
    this.keepOwn = keepOwn;
    this.source = source;
    this.problems = problems;
  }

  /**
   * Returns the node with every reference into another file replaced by what it stands for. What comes from
   * another file brings along what it refers to there.
   *
   * @param file the file the node is from
   * @param keepOwn whether references inside the file itself stay as they are, because the reader follows them
   * @param problems receives every reference that cannot be followed
   */
  static JsonNode inline(Path file, JsonNode node, boolean keepOwn, Source source, List<String> problems) {
    Path home = file.toAbsolutePath().normalize();
    References references = new References(home, keepOwn, source, problems);
    references.document = node;
    return references.inline(home, node);
  }

  private JsonNode inline(Path file, JsonNode node) {
    if (node instanceof ArrayNode list) {
      ArrayNode copy = list.arrayNode();
      list.forEach(one -> copy.add(inline(file, one)));
      return copy;
    }
    if (!(node instanceof ObjectNode object)) return node;
    if (!object.path("$ref").isTextual() || keepOwn && file.equals(home) && object.path("$ref").asText().startsWith("#")) {
      if (object.path("$ref").isTextual()) checkOwn(file, object.path("$ref").asText());
      ObjectNode copy = object.objectNode();
      object.properties().forEach(member -> copy.set(member.getKey(), inline(file, member.getValue())));
      return copy;
    }
    String reference = object.path("$ref").asText();
    String where = "$ref " + reference + " in " + file.getFileName();
    String[] parts = reference.split("#", 2);
    Path target = parts[0].isEmpty() ? file : file.resolveSibling(parts[0]).normalize();
    String place = target + "#" + (parts.length == 2 ? parts[1] : "");
    if (object.size() > 1) {
      TreeSet<String> beside = new TreeSet<>();
      object.fieldNames().forEachRemaining(beside::add);
      beside.remove("$ref");
      problems.add(where + ": has " + beside + " beside it, which would change what the other file describes");
    }
    if (around.contains(place)) {
      problems.add(where + ": leads back to itself");
      return object.objectNode();
    }
    JsonNode found;
    try {
      found = read(target).at(parts.length == 2 ? parts[1] : "");
    } catch (IOException | UncheckedIOException e) {
      problems.add(where + ": the file cannot be read");
      return object.objectNode();
    } catch (IllegalArgumentException e) {
      problems.add(where + ": what follows # must be empty or start with /");
      return object.objectNode();
    }
    if (found.isMissingNode()) {
      problems.add(where + ": nothing is there");
      return object.objectNode();
    }
    around.push(place);
    JsonNode inlined = inline(target, found);
    around.pop();
    return inlined;
  }

  /** A reference that the reader follows itself must lead somewhere, or the reader meets nothing there. */
  private void checkOwn(Path file, String reference) {
    String where = "$ref " + reference + " in " + file.getFileName();
    try {
      if (document.at(reference.substring(1)).isMissingNode()) problems.add(where + ": nothing is there");
    } catch (IllegalArgumentException e) {
      problems.add(where + ": what follows # must be empty or start with /");
    }
  }

  private JsonNode read(Path file) throws IOException {
    JsonNode known = files.get(file);
    if (known == null) files.put(file, known = source.read(file));
    return known;
  }
}
