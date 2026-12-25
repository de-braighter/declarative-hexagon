package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Declarations;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The pages of text of ui.yaml, each read from a file beside it. A text is a file of its own, never a link, of at most
 * 64 KiB of UTF-8, and its path is none of the contract's. A member of the wrong form is left out, since the schema of
 * ui.yaml names it already.
 */
final class Texts {
  /** The largest text, in bytes. */
  static final int MAX_BYTES = 65_536;
  /** The name of a file of text, as the schema of ui.yaml allows it: below the folder of ui.yaml, never above. */
  private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*\\.md");
  private static final Pattern PATH = Pattern.compile("/[a-z0-9][a-z0-9-]*");

  private final Declarations declarations;
  private final String place;
  private final List<String> problems;

  /** @param place what stands before the paths of the texts, as before those of the resources */
  Texts(Declarations declarations, String place, List<String> problems) {
    this.declarations = declarations;
    this.place = place;
    this.problems = problems;
  }

  /** Puts the texts into the view, if ui.yaml names any. */
  void put(ObjectNode view, JsonNode differences) {
    JsonNode texts = differences.path("texts");
    if (!texts.isObject()) return;
    ArrayNode shown = view.putArray("texts");
    texts.fields().forEachRemaining(text -> {
      ObjectNode one = text(text.getKey(), text.getValue());
      if (one != null) shown.add(one);
    });
  }

  private ObjectNode text(String path, JsonNode own) {
    String where = "ui: texts: " + path;
    if (!PATH.matcher(path).matches() || !own.path("title").isTextual() || !own.path("text").isTextual()) return null;
    if (declarations.resources().containsKey(path)) {
      problems.add(where + ": the contract has a resource there");
      return null;
    }
    String name = own.path("text").asText();
    if (!NAME.matcher(name).matches()) return null;
    String content = content(where, name);
    if (content == null) return null;
    ObjectNode one = JsonNodeFactory.instance.objectNode().put("path", place + path);
    return one.put("title", own.path("title").asText()).put("text", content);
  }

  /** The words of the file, or null with the problem added. */
  private String content(String where, String name) {
    byte[] bytes = BesideFile.read(declarations.ui(), where, name, MAX_BYTES, problems);
    if (bytes == null) return null;
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    } catch (CharacterCodingException e) {
      return refused(where + ": " + name + " is not UTF-8");
    }
  }

  private String refused(String problem) {
    problems.add(problem);
    return null;
  }
}
