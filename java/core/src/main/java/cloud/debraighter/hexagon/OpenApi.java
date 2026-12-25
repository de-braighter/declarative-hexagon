package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLParser;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.AnchorNode;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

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
  static Set<String> mistakes(JsonNode document) throws IOException {
    Set<String> found = new TreeSet<>();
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

  /**
   * Reads a contract. What it borrows from another file is put in its place, and the references that could
   * not be followed are added to problems.
   */
  static JsonNode read(Path file, ObjectMapper yaml, List<String> problems) throws IOException {
    return References.inline(file, read(file, yaml), true, other -> read(other, yaml), problems);
  }

  /**
   * Reads one file. Jackson reads an alias as the name of its anchor, which can be the name of another
   * role, so what it stands for is put in its place first.
   */
  private static JsonNode read(Path file, ObjectMapper yaml) throws IOException {
    YamlVersions.check(file);
    if (!hasAlias(file)) return yaml.readTree(file.toFile());
    try (Reader reader = Files.newBufferedReader(file)) {
      return expand(new Yaml().compose(reader), yaml, Collections.newSetFromMap(new IdentityHashMap<>()));
    }
  }

  private static boolean hasAlias(Path file) throws IOException {
    try (YAMLParser parser = new YAMLFactory().createParser(file.toFile())) {
      while (parser.nextToken() != null) if (parser.isCurrentAlias()) return true;
      return false;
    }
  }

  private static JsonNode expand(Node node, ObjectMapper yaml, Set<Node> around) throws IOException {
    Node real = node instanceof AnchorNode anchor ? anchor.getRealNode() : node;
    if (real instanceof ScalarNode scalar) {
      if (!scalar.isPlain()) return yaml.getNodeFactory().textNode(scalar.getValue());
      JsonNode value = yaml.readTree(scalar.getValue());
      return value.isMissingNode() ? yaml.nullNode() : value;
    }
    if (!around.add(real)) throw new IllegalArgumentException("An alias in the contract stands for something around it");
    JsonNode expanded;
    if (real instanceof SequenceNode sequence) {
      ArrayNode list = yaml.createArrayNode();
      for (Node one : sequence.getValue()) list.add(expand(one, yaml, around));
      expanded = list;
    } else {
      ObjectNode object = yaml.createObjectNode();
      for (NodeTuple member : ((MappingNode) real).getValue()) {
        String name = expand(member.getKeyNode(), yaml, around).asText();
        if (object.has(name)) throw new IllegalArgumentException("The contract has '" + name + "' twice at the same place");
        object.set(name, expand(member.getValueNode(), yaml, around));
      }
      expanded = object;
    }
    around.remove(real);
    return expanded;
  }
}
