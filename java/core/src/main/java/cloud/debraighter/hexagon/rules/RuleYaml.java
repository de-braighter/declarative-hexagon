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
import java.util.regex.Pattern;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.AnchorNode;
import org.yaml.snakeyaml.nodes.CollectionNode;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/** Parses data nodes, preserving scalar text so expressions never pass through a floating-point value. */
final class RuleYaml {
  /** The most code points of a document, and of aliases to a collection, as SnakeYAML's defaults set them. */
  static final int MAX_DOCUMENT_CODE_POINTS = 3_145_728;
  static final int MAX_COLLECTION_ALIASES = 50;
  // A backslash before a slash: YAML 1.2 reads it as an escape, YAML 1.1 refuses it.
  private static final Pattern DIVERGENT_ESCAPE = Pattern.compile("\\\\/");
  // A carriage return that no line feed follows ends a line in YAML 1.1 only.
  private static final Pattern LONE_CARRIAGE_RETURN = Pattern.compile("\r(?!\n)");

  private RuleYaml() {}

  static Map<String, Object> read(Path path) throws IOException {
    return read(Files.readString(path), path.toString());
  }

  static Map<String, Object> read(String source, String description) {
    LoaderOptions options = new LoaderOptions();
    options.setAllowDuplicateKeys(false);
    try {
      checkSource(source);
      var document = new Yaml(options).compose(new StringReader(source));
      require(collectionAliasesOf(document, Collections.newSetFromMap(new IdentityHashMap<>())) <= MAX_COLLECTION_ALIASES,
          "more than " + MAX_COLLECTION_ALIASES + " aliases to collections");
      return mapping(value(document, Collections.newSetFromMap(new IdentityHashMap<>())), "document");
    } catch (RuntimeException error) {
      throw new IllegalArgumentException(description + ": " + error.getMessage(), error);
    }
  }

  /** Refuses a document outside the subset of YAML that every build reads alike (docs/rules.md). */
  static void checkSource(String source) {
    require(source.codePoints().allMatch(RuleYaml::isAdmitted), "special characters are not allowed");
    require(source.codePointCount(0, source.length()) <= MAX_DOCUMENT_CODE_POINTS,
        "a document beyond " + MAX_DOCUMENT_CODE_POINTS + " code points");
    require(!DIVERGENT_ESCAPE.matcher(source).find(), "a backslash before a slash");
    require(!LONE_CARRIAGE_RETURN.matcher(source).find(), "a carriage return without a line feed");
  }

  // SnakeYAML's printable ranges, without a raw tab (the escape \t stays), NEL, U+2028, U+2029 and the byte order mark, which YAML 1.1 and 1.2
  // read apart.
  private static boolean isAdmitted(int point) {
    return point == '\n' || point == '\r' || point >= 0x20 && point <= 0x7E
        || point >= 0xA0 && point <= 0xD7FF && point != 0x2028 && point != 0x2029
        || point >= 0xE000 && point <= 0xFFFD && point != 0xFEFF || point >= 0x10000 && point <= 0x10FFFF;
  }

  /** The references to a collection met before: each is an alias, however deep the aliases nest. */
  private static int collectionAliasesOf(Node node, Set<Node> seen) {
    if (node == null) return 0;
    Node actual = node instanceof AnchorNode anchor ? anchor.getRealNode() : node;
    if (actual instanceof CollectionNode<?> && !seen.add(actual)) return 1;
    int aliases = 0;
    if (actual instanceof SequenceNode sequence) {
      for (Node item : sequence.getValue()) aliases += collectionAliasesOf(item, seen);
    } else if (actual instanceof MappingNode mapping) {
      for (var pair : mapping.getValue()) {
        aliases += collectionAliasesOf(pair.getKeyNode(), seen) + collectionAliasesOf(pair.getValueNode(), seen);
      }
    }
    return aliases;
  }

  /** A quoted or plain scalar must stay on one line, since YAML 1.1 and 1.2 fold such a scalar apart. */
  private static void checkLines(ScalarNode scalar) {
    boolean flow = switch (scalar.getScalarStyle()) {
      case PLAIN, SINGLE_QUOTED, DOUBLE_QUOTED -> true;
      default -> false;
    };
    require(!flow || scalar.getStartMark().getLine() == scalar.getEndMark().getLine(), "a scalar over several lines");
  }

  /** A flow collection must stay on one line, since YAML 1.1 and 1.2 indent its continuation apart. */
  private static void checkFlowLines(Node node) {
    Node actual = node instanceof AnchorNode anchor ? anchor.getRealNode() : node;
    require(!isFlow(actual) || actual.getStartMark().getLine() == actual.getEndMark().getLine(),
        "a flow collection over several lines");
  }

  private static boolean isFlow(Node node) {
    return node instanceof CollectionNode<?> collection && collection.getFlowStyle() == DumperOptions.FlowStyle.FLOW;
  }

  // Checks the flow collections that a block collection holds. A flow collection at the root, as in a JSON
  // document, may span lines: both readers indent it alike.
  private static void checkFlowChildren(Node node) {
    if (isFlow(node)) return;
    if (node instanceof SequenceNode sequence) sequence.getValue().forEach(RuleYaml::checkFlowLines);
    if (node instanceof MappingNode mapping) mapping.getValue().forEach(pair -> checkFlowLines(pair.getValueNode()));
  }

  private static Object value(Node node, Set<Node> active) {
    require(node != null, "empty document");
    Node actual = node instanceof AnchorNode anchor ? anchor.getRealNode() : node;
    require(active.add(actual), "recursive YAML alias");
    try {
      if (actual instanceof ScalarNode scalar) {
        checkLines(scalar);
        return scalar.getValue();
      }
      checkFlowChildren(actual);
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
