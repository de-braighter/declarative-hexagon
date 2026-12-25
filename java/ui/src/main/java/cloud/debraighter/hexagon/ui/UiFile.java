package cloud.debraighter.hexagon.ui;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.events.CollectionStartEvent;
import org.yaml.snakeyaml.events.Event;
import org.yaml.snakeyaml.events.ScalarEvent;

/**
 * Reads ui.yaml as every build reads it: as UTF-8, up to the end of its first document. YAML 1.1 and 1.2 differ
 * where the file names a type by a tag, such as !!str, or breaks a line by U+0085, U+2028 or U+2029, so such a file
 * cannot be read, nor can one whose words a reader of YAML would have to explain in words of its own.
 */
final class UiFile {
  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  static final String UNREADABLE = "ui: the file cannot be read";
  static final String NO_YAML = "ui: the file cannot be read as YAML";

  private UiFile() {}

  /** The tree of the file, or missing with the problem added. */
  static JsonNode read(Path file, List<String> problems) {
    String text;
    try {
      text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString();
    } catch (CharacterCodingException e) {
      return refused(NO_YAML, problems);
    } catch (IOException e) {
      return refused(UNREADABLE, problems);
    }
    try {
      if (holdsLineBreaksBeyondAscii(text) || holdsTags(text)) return refused(NO_YAML, problems);
      return YAML.readTree(text);
    } catch (JsonProcessingException | RuntimeException e) {
      // SnakeYAML throws its own unchecked exceptions where the events break; the words are its own.
      return refused(NO_YAML, problems);
    }
  }

  private static JsonNode refused(String problem, List<String> problems) {
    problems.add(problem);
    return YAML.missingNode();
  }

  private static boolean holdsLineBreaksBeyondAscii(String text) {
    return text.indexOf('\u0085') >= 0 || text.indexOf('\u2028') >= 0 || text.indexOf('\u2029') >= 0;
  }

  /** Whether a node of the first document names its type by a tag. */
  private static boolean holdsTags(String text) {
    for (Event event : new Yaml().parse(new StringReader(text))) {
      if (event.is(Event.ID.DocumentEnd)) return false;
      String tag = event instanceof ScalarEvent scalar ? scalar.getTag()
          : event instanceof CollectionStartEvent collection ? collection.getTag() : null;
      if (tag != null && !tag.equals("!")) return true;
    }
    return false;
  }
}
