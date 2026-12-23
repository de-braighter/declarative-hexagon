package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.DocumentCheck;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The documents that the weave file names: one definition per resource, checked against the contract at the start.
 * An entry without a body shows the default document of its resource. Every path of a definition must be a property
 * of the item, and the definition is built once with an item of every property and once with an item of the required
 * ones alone, so a mistake is one of the start and not of the first print.
 */
public final class DeclaredDocuments implements DocumentCheck {
  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  private static final TypeReference<LinkedHashMap<String, Object>> OBJECT = new TypeReference<>() {};
  /** A name that a path of a definition can read. */
  private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
  private static final String LEAST = "an item that holds only what the contract requires: ";
  private static final String BRANCHES = "with every block shown: ";
  /** What the schema says of a key that it does not know. */
  private static final List<String> UNKNOWN = List.of("is not defined in the schema", "is not evaluated and the schema does not allow");

  /** A definition with the schema of the item it shows. */
  private record Declared(Map<String, Object> definition, ItemSchema schema) {}

  /** Replaced as a whole by a check, so a reader sees the documents of one application. */
  private volatile Map<String, Declared> byPath = Map.of();

  /** Registers these documents, so that the weaver reads the file that the weave file names. */
  public Aspect aspect() {
    return registry -> registry.documents(this);
  }

  /** The paths of the resources that have a document, once the application is checked, in the order of the alphabet. */
  public List<String> paths() {
    return byPath.keySet().stream().sorted().toList();
  }

  /**
   * The model of the document of a resource for one of its items.
   *
   * @throws IllegalArgumentException if the resource has no document, or the item does not fit the definition
   */
  public Map<String, Object> model(String path, ObjectNode item) {
    Declared declared = byPath.get(path);
    if (declared == null) throw new IllegalArgumentException(path + ": no document is declared for this resource");
    return Documents.model(declared.definition(), declared.schema().read(YAML.convertValue(item, OBJECT)), null, null);
  }

  @Override
  public void check(Declarations declarations, List<String> problems) {
    byPath = Map.of();
    if (declarations.documents() == null || !problems.isEmpty()) return;
    JsonNode file;
    try {
      file = YAML.readTree(declarations.documents().toFile());
    } catch (IOException e) {
      problems.add("documents: " + e.getMessage());
      return;
    }
    List<String> mistakes = mistakes(file);
    mistakes.forEach(problems::add);
    if (!mistakes.isEmpty()) return;
    Map<String, Declared> read = new TreeMap<>();
    file.path("documents").properties().forEach(entry -> {
      Resource resource = declarations.resources().get(entry.getKey());
      if (resource == null || !resource.http()) {
        problems.add("documents: " + entry.getKey() + ": the contract has no such resource");
        return;
      }
      ItemSchema schema = new ItemSchema(resource.schema(), resource.schema());
      Map<String, Object> definition = entry.getValue().isObject() ? YAML.convertValue(entry.getValue(), OBJECT) : new LinkedHashMap<>();
      standard(resource, schema).forEach(definition::putIfAbsent);
      try {
        Documents.check(definition, schema.shape());
        if (schema.isCertain()) tryOut(definition, schema);
        read.put(entry.getKey(), new Declared(definition, schema));
      } catch (IllegalArgumentException e) {
        problems.add("documents: " + entry.getKey() + ": " + e.getMessage());
      }
    });
    if (problems.isEmpty()) byPath = Collections.unmodifiableMap(read); // a copy would lose the order
  }

  /**
   * Builds the document of items that the contract allows, so that what only a build finds is found at the start:
   * a value that its format cannot show, a block that does not fit, and a property that an item may leave out.
   */
  private static void tryOut(Map<String, Object> definition, ItemSchema schema) {
    Documents.model(definition, schema.full(), null, null);
    at(BRANCHES, () -> Documents.model(shownAlways(definition), schema.full(), null, null));
    at(LEAST, () -> Documents.model(definition, schema.least(), null, null));
  }

  private static void at(String what, Runnable build) {
    try {
      build.run();
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(what + e.getMessage(), e);
    }
  }

  /** The definition without its conditions, so that a block which the tried item does not reach is built too. */
  private static Map<String, Object> shownAlways(Map<String, Object> definition) {
    Map<String, Object> copy = new LinkedHashMap<>(definition);
    for (String part : List.of("body", "header", "footer")) copy.computeIfPresent(part, (key, value) -> unconditional(value));
    return copy;
  }

  private static Object unconditional(Object value) {
    if (value instanceof List<?> list) return list.stream().map(DeclaredDocuments::unconditional).toList();
    if (!(value instanceof Map<?, ?> map)) return value;
    Map<Object, Object> copy = new LinkedHashMap<>();
    map.forEach((key, member) -> {
      boolean blocks = List.of("body", "row", "first", "rest").contains(key);
      if (!"if".equals(key)) copy.put(key, blocks ? unconditional(member) : member);
    });
    return copy;
  }

  private static List<String> mistakes(JsonNode file) {
    try (InputStream schema = DeclaredDocuments.class.getResourceAsStream("/documents.schema.json")) {
      List<String> all = JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(schema).validate(file).stream()
          .map(mistake -> "documents: " + mistake.getMessage()).sorted().distinct().toList();
      // An unknown key fails every form that its block may have. Only the key itself says what is wrong.
      List<String> unknown = all.stream().filter(mistake -> UNKNOWN.stream().anyMatch(mistake::contains)).toList();
      return unknown.isEmpty() ? all : unknown;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * The document of a resource that declares nothing: the item's name as the title, its values as fields, and a table
   * for each of its lists. A property that is only written, or whose name no path can read, is left out.
   */
  private static Map<String, Object> standard(Resource resource, ItemSchema schema) {
    List<Object> fields = new ArrayList<>();
    List<Object> tables = new ArrayList<>();
    resource.properties().forEach((name, declared) -> {
      JsonNode property = schema.resolved(declared);
      if (!shown(name, property)) return;
      if (schema.isList(property)) {
        tables.add("## " + label(name));
        tables.add(Map.of("table", name));
      } else if (property.path("properties").isEmpty()) {
        fields.add(Map.of(label(name), name));
      } else {
        property.path("properties").properties().forEach(member -> {
          JsonNode inner = schema.resolved(member.getValue());
          boolean plain = shown(member.getKey(), inner) && inner.path("properties").isEmpty() && !schema.isList(inner);
          if (plain) fields.add(Map.of(label(name) + " " + member.getKey(), name + "." + member.getKey()));
        });
      }
    });
    List<Object> body = new ArrayList<>();
    if (!fields.isEmpty()) body.add(Map.of("fields", fields));
    body.addAll(tables);
    if (body.isEmpty()) body.add("");
    Map<String, Object> definition = new LinkedHashMap<>();
    definition.put("title", resource.name());
    definition.put("body", body);
    return definition;
  }

  private static boolean shown(String name, JsonNode property) {
    return NAME.matcher(name).matches() && !property.path("writeOnly").asBoolean();
  }

  private static String label(String name) {
    return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
  }
}
