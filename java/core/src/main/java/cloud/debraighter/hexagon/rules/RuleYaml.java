package cloud.debraighter.hexagon.rules;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.AnchorNode;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/** Parses data nodes, preserving scalar text so expressions never pass through a floating-point value. */
final class RuleYaml {
  private RuleYaml() {}

  static Map<String, Object> read(Path path) throws IOException {
    return read(Files.readString(path), path.toString());
  }

  static Map<String, Object> read(String source, String description) {
    LoaderOptions options = new LoaderOptions();
    options.setAllowDuplicateKeys(false);
    try {
      var document = new Yaml(options).compose(new StringReader(source));
      return mapping(value(document, Collections.newSetFromMap(new IdentityHashMap<>())), "document");
    } catch (RuntimeException error) {
      throw new IllegalArgumentException(description + ": " + error.getMessage(), error);
    }
  }

  private static Object value(Node node, Set<Node> active) {
    require(node != null, "empty document");
    Node actual = node instanceof AnchorNode anchor ? anchor.getRealNode() : node;
    require(active.add(actual), "recursive YAML alias");
    try {
      if (actual instanceof ScalarNode scalar) {
        return scalar.getValue();
      }
      if (actual instanceof SequenceNode sequence) {
        List<Object> entries = new ArrayList<>();
        for (Node item : sequence.getValue()) entries.add(value(item, active));
        return List.copyOf(entries);
      }
      if (actual instanceof MappingNode mapping) {
        Map<String, Object> entries = new LinkedHashMap<>();
        for (var pair : mapping.getValue()) {
          String key = text(value(pair.getKeyNode(), active), "mapping key");
          require(!entries.containsKey(key), "duplicate key '" + key + "'");
          entries.put(key, value(pair.getValueNode(), active));
        }
        return Collections.unmodifiableMap(entries);
      }
      throw new IllegalArgumentException("unsupported YAML node");
    } finally {
      active.remove(actual);
    }
  }

  static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  @SuppressWarnings("unchecked")
  static Map<String, Object> mapping(Object value, String where) {
    require(value instanceof Map<?, ?>, "expected a mapping for " + where);
    return (Map<String, Object>) value;
  }

  @SuppressWarnings("unchecked")
  static List<Object> sequence(Object value, String where) {
    require(value instanceof List<?>, "expected an array for " + where);
    return (List<Object>) value;
  }

  static String text(Object value, String where) {
    require(value instanceof String, "expected a scalar for " + where);
    return (String) value;
  }
}
