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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The documents that the weave file names: one definition per resource, checked against the contract at the start.
 * An empty entry is the default document of its resource. Every path of a definition must be a property of the item,
 * so a renamed property is a mistake of the start and not of the first print.
 */
public final class DeclaredDocuments implements DocumentCheck {
  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  private static final TypeReference<LinkedHashMap<String, Object>> OBJECT = new TypeReference<>() {};
  /** A schema that names itself is followed this deep, then left open. */
  private static final int DEEPEST = 8;

  /** A definition with the schema of the item it shows. */
  private record Declared(Map<String, Object> definition, ObjectNode schema) {}

  private final Map<String, Declared> byPath = new TreeMap<>();

  /** Registers these documents, so that the weaver reads the file that the weave file names. */
  public Aspect aspect() {
    return registry -> registry.documents(this);
  }

  /** The paths of the resources that have a document, once the application is checked. */
  public List<String> paths() {
    return List.copyOf(byPath.keySet());
  }

  /**
   * The model of the document of a resource for one of its items.
   *
   * @throws IllegalArgumentException if the resource has no document, or the item does not fit the definition
   */
  public Map<String, Object> model(String path, ObjectNode item) {
    Declared declared = byPath.get(path);
    if (declared == null) throw new IllegalArgumentException(path + ": no document is declared for this resource");
    Map<String, Object> data = YAML.convertValue(item, OBJECT);
    complete(data, declared.schema(), declared.schema(), DEEPEST);
    return Documents.model(declared.definition(), data, null, null);
  }

  @Override
  public void check(Declarations declarations, List<String> problems) {
    byPath.clear();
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
    file.path("documents").properties().forEach(entry -> {
      Resource resource = declarations.resources().get(entry.getKey());
      if (resource == null || !resource.http()) {
        problems.add("documents: " + entry.getKey() + ": the contract has no such resource");
        return;
      }
      Map<String, Object> definition = entry.getValue().isEmpty() ? standard(resource) : YAML.convertValue(entry.getValue(), OBJECT);
      try {
        Documents.check(definition, shape(resource.schema(), resource.schema(), DEEPEST));
        byPath.put(entry.getKey(), new Declared(definition, resource.schema()));
      } catch (IllegalArgumentException e) {
        problems.add("documents: " + entry.getKey() + ": " + e.getMessage());
      }
    });
  }

  private static List<String> mistakes(JsonNode file) {
    try (InputStream schema = DeclaredDocuments.class.getResourceAsStream("/documents.schema.json")) {
      return JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(schema).validate(file).stream()
          .map(mistake -> "documents: " + mistake.getMessage()).sorted().toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * The document of a resource that declares nothing: the item's name as the title, its values as fields, and a table
   * for each of its lists.
   */
  private static Map<String, Object> standard(Resource resource) {
    List<Object> fields = new ArrayList<>();
    List<Object> tables = new ArrayList<>();
    resource.properties().forEach((name, declared) -> {
      JsonNode property = resolved(declared, resource.schema());
      if (property.path("type").asText().equals("array")) {
        tables.add("## " + label(name));
        tables.add(Map.of("table", name));
      } else if (property.path("properties").isEmpty()) {
        fields.add(Map.of(label(name), name));
      } else {
        property.path("properties").properties().forEach(member -> {
          boolean plain = resolved(member.getValue(), resource.schema()).path("properties").isEmpty()
              && !resolved(member.getValue(), resource.schema()).path("type").asText().equals("array");
          if (plain) fields.add(Map.of(label(name) + " " + member.getKey(), name + "." + member.getKey()));
        });
      }
    });
    List<Object> body = new ArrayList<>();
    if (!fields.isEmpty()) body.add(Map.of("fields", fields));
    body.addAll(tables);
    Map<String, Object> definition = new LinkedHashMap<>();
    definition.put("title", resource.name());
    definition.put("body", body);
    return definition;
  }

  private static String label(String name) {
    return name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + name.substring(1);
  }

  private static JsonNode resolved(JsonNode schema, JsonNode root) {
    String reference = schema.path("$ref").asText();
    return reference.startsWith("#/") ? root.at(reference.substring(1)) : schema;
  }

  /** What the contract says an item holds. Where it says nothing certain, every path is taken. */
  private static Shape shape(JsonNode given, JsonNode root, int depth) {
    JsonNode schema = resolved(given, root);
    if (depth == 0 || !schema.isObject()) return Shape.OPEN;
    if (schema.path("type").asText().equals("array")) {
      JsonNode items = resolved(schema.path("items"), root);
      return Shape.listOf(shape(items, root, depth - 1), !items.path("properties").isEmpty() || !items.has("type"));
    }
    if (schema.path("properties").isEmpty()) return schema.has("type") && !schema.path("type").asText().equals("object") ? Shape.VALUE : Shape.OPEN;
    if (schema.has("additionalProperties") && !schema.path("additionalProperties").isBoolean()) return Shape.OPEN;
    Map<String, Shape> members = new LinkedHashMap<>();
    schema.path("properties").properties().forEach(property -> members.put(property.getKey(), shape(property.getValue(), root, depth - 1)));
    return Shape.of(members);
  }

  /** A property that the contract declares and the item leaves out is held without a value, so its path reads nothing instead of failing. */
  @SuppressWarnings("unchecked") // the item was converted to maps and lists
  private static void complete(Object value, JsonNode given, JsonNode root, int depth) {
    JsonNode schema = resolved(given, root);
    if (depth == 0 || !schema.isObject()) return;
    if (value instanceof List<?> rows) {
      for (Object row : rows) complete(row, schema.path("items"), root, depth - 1);
    } else if (value instanceof Map<?, ?> map) {
      Map<String, Object> object = (Map<String, Object>) map;
      schema.path("properties").properties().forEach(property -> {
        object.putIfAbsent(property.getKey(), null);
        complete(object.get(property.getKey()), property.getValue(), root, depth - 1);
      });
    }
  }
}
