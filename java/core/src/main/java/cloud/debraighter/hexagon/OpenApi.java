package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLParser;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Checks a contract against the schema that the OpenAPI Initiative publishes. A field at the wrong place
 * has no effect in any tool, and its author believes in it. With {@code security}, that opens a door.
 */
final class OpenApi {
  private static final Set<String> NOT_KNOWN = Set.of("unevaluatedProperties", "additionalProperties");

  /** @param place the names on the way to what is wrong */
  private record Mistake(List<String> place, String text) {
    boolean isAbove(Mistake other) {
      return other.place.size() > place.size() && other.place.subList(0, place.size()).equals(place);
    }

    @Override
    public String toString() {
      return String.join(" ", place) + ": " + text;
    }
  }

  private OpenApi() {}

  /** What is wrong with the form of the contract. */
  static Set<String> mistakes(Path file, JsonNode document) throws IOException {
    Set<String> found = new TreeSet<>(aliases(file));
    String version = document.path("openapi").asText();
    boolean old = version.startsWith("3.0.");
    if (!old && !version.startsWith("3.1.")) {
      found.add("openapi: only the versions 3.0 and 3.1 are supported, found '" + version + "'");
      return found;
    }
    List<Mistake> mistakes = new ArrayList<>();
    try (InputStream schema = OpenApi.class.getResourceAsStream(old ? "/openapi/3.0.json" : "/openapi/3.1.json")) {
      JsonSchemaFactory.getInstance(old ? VersionFlag.V4 : VersionFlag.V202012).getSchema(schema).validate(document)
          .forEach(message -> mistakes.add(mistake(message)));
    }
    mistakes.stream()
        // The schema repeats a mistake for everything around it.
        .filter(mistake -> mistakes.stream().noneMatch(mistake::isAbove))
        // The contract says more about this one.
        .filter(mistake -> !isSecurity(mistake.place()))
        .forEach(mistake -> found.add(mistake.toString()));
    return found;
  }

  private static Mistake mistake(ValidationMessage message) {
    List<String> place = new ArrayList<>();
    for (int i = 0; i < message.getInstanceLocation().getNameCount(); i++) {
      place.add(message.getInstanceLocation().getName(i));
    }
    if (NOT_KNOWN.contains(message.getType()) && message.getProperty() != null) {
      place.add(message.getProperty());
      return new Mistake(place, "has no effect, because OpenAPI does not know it at this place");
    }
    return new Mistake(place, message.getError());
  }

  private static boolean isSecurity(List<String> place) {
    return !place.isEmpty() && place.getFirst().equals("security") && place.size() > 1
        || place.size() > 3 && place.getFirst().equals("paths") && place.get(3).equals("security");
  }

  /** An alias would be read as the name of its anchor, which can be the name of another role. */
  private static List<String> aliases(Path file) throws IOException {
    List<String> found = new ArrayList<>();
    try (YAMLParser parser = new YAMLFactory().createParser(file.toFile())) {
      while (parser.nextToken() != null) {
        if (parser.isCurrentAlias()) {
          found.add("line " + parser.currentTokenLocation().getLineNr() + ": the alias *" + parser.getText()
              + " is not supported in a contract, use $ref or write it out");
        }
      }
    }
    return found;
  }
}
