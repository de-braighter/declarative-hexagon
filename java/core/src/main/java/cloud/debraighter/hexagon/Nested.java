package cloud.debraighter.hexagon;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamWriteFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.HashSet;
import java.util.Set;

/** The lists and objects inside an item. */
public final class Nested {
  private static final ObjectMapper JSON = JsonMapper.builder(LongTexts.factory()).enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN).build();

  private Nested() {}

  /** Whether a property of this type holds more than one value. */
  public static boolean is(String type) {
    return type.equals("array") || type.equals("object");
  }

  /** The one text of a list or an object. A store compares it, so nobody else may write it in another way. */
  public static String text(JsonNode value) {
    try {
      // What was read once is written the same way ever after: 3500.0 and 3500 are one number.
      return JSON.writeValueAsString(JSON.readTree(JSON.writeValueAsString(value)));
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("A list or an object cannot be written", e);
    }
  }

  /** What a text stands for. A text that nobody has written with {@link #text} may stay a text, which no contract of a list accepts. */
  public static JsonNode value(String text) {
    try {
      JsonNode value = JSON.readTree(text);
      return value.isMissingNode() ? JsonNodeFactory.instance.textNode(text) : value;
    } catch (JsonProcessingException e) {
      return JsonNodeFactory.instance.textNode(text);
    }
  }

  /** The schema that a reference leads to, or the schema itself. */
  public static JsonNode resolved(JsonNode schema, JsonNode root) {
    Set<String> seen = new HashSet<>();
    JsonNode found = schema;
    while (found.path("$ref").asText().startsWith("#/") && seen.add(found.get("$ref").asText())) {
      found = root.at(found.get("$ref").asText().substring(1));
    }
    return found;
  }
}
