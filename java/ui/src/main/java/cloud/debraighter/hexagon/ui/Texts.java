package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Declarations;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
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
  private final List<String> problems;

  Texts(Declarations declarations, List<String> problems) {
    this.declarations = declarations;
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
    ObjectNode one = JsonNodeFactory.instance.objectNode().put("path", path);
    return one.put("title", own.path("title").asText()).put("text", content);
  }

  /** The words of the file, or null with the problem added. */
  private String content(String where, String name) {
    Path folder = declarations.ui().toAbsolutePath().getParent();
    Path file = folder;
    for (String segment : name.split("/")) {
      file = file.resolve(segment);
      if (Files.isSymbolicLink(file)) return refused(where + ": " + name + " is a link, and a text is a file only");
    }
    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return refused(where + ": " + name + " is no file");
    try {
      if (Files.size(file) > MAX_BYTES) return refused(where + ": " + name + " is larger than 65536 bytes");
      byte[] bytes = Files.readAllBytes(file);
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    } catch (CharacterCodingException e) {
      return refused(where + ": " + name + " is not UTF-8");
    } catch (IOException e) {
      return refused(where + ": " + name + " cannot be read");
    }
  }

  private String refused(String problem) {
    problems.add(problem);
    return null;
  }
}
