package cloud.debraighter.hexagon.rules;

import static cloud.debraighter.hexagon.rules.Kernel.Kind.*;
import static cloud.debraighter.hexagon.rules.RuleYaml.*;

import cloud.debraighter.hexagon.rules.Kernel.Kind;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Resolves the supported OpenAPI shapes and constraints into portable rule contracts. */
final class RuleTypes {
  private static final Set<String> ANNOTATIONS = Set.of(
      "description", "title", "$comment", "example", "examples", "default", "readOnly", "writeOnly", "deprecated", "format");
  /** The most schemas nested in one another, through $ref too, and the most schemas that one reference reads. */
  static final int MAX_SCHEMA_NESTING = 50;
  static final int MAX_SCHEMA_PARTS = 1_000;
  // A tilde that names no escape, found anywhere in a segment, line terminators included.
  private static final Pattern BAD_ESCAPE = Pattern.compile("~(?![01])");
  // A bound and a length take ASCII digits alone, so that Node and Java read the same texts as numbers.
  private static final Pattern DECIMAL = Pattern.compile("[+-]?[0-9]*(\\.[0-9]*)?([eE][+-]?[0-9]+)?");
  private static final Pattern LENGTH = Pattern.compile("[+-]?[0-9]+");
  private final Map<String, Path> schemas;
  private int nesting;
  private int parts;
  private final Map<String, Map<String, Object>> documents = new LinkedHashMap<>();

  /** The format of a text that holds a date. */
  static final String DATE = "date";

  RuleTypes(Map<String, Path> schemas) {
    this.schemas = Map.copyOf(schemas);
  }

  RuleTypes(Map<String, Path> schemas, Map<String, Map<String, Object>> snapshots) {
    this(schemas);
    documents.putAll(snapshots);
  }

  /** The scalar contract must be completely enforced at the storage boundary. */
  static Type outputType(Map<String, Object> schema) {
    Type result = new RuleTypes(Map.of()).shape(Map.of(), schema, new LinkedHashSet<>());
    require(!result.nullable() && result.kind() != OBJECT && result.kind() != ARRAY,
        "expected a non-null scalar output contract");
    if (!schema.containsKey("format")) return result;
    String format = text(schema.get("format"), "format");
    if (result.kind() == STRING && format.equals(DATE)) return result;
    require(result.kind() == INTEGER && Set.of("int32", "int64").contains(format),
        "unsupported output format '" + format + "'");
    if (format.equals("int64")) return result;
    String minimum = result.minimum() == null ? Integer.toString(Integer.MIN_VALUE)
        : new BigDecimal(result.minimum()).max(BigDecimal.valueOf(Integer.MIN_VALUE)).toPlainString();
    String maximum = result.maximum() == null ? Integer.toString(Integer.MAX_VALUE)
        : new BigDecimal(result.maximum()).min(BigDecimal.valueOf(Integer.MAX_VALUE)).toPlainString();
    return type(INTEGER, false, Map.of(), Set.of(), null, List.of(), minimum, maximum,
        null, null, true, false);
  }

  Type contract(Object value) {
    if (value instanceof List<?>) {
      return type(STRING, false, Map.of(), Set.of(), null, labels(value, "enumeration"),
          null, null, null, null, true, false);
    }
    String name = text(value, "type");
    int marker = name.indexOf('#');
    if (marker < 0) {
      Kind scalar = kind(name);
      require(scalar != ARRAY && scalar != OBJECT, "use a schema reference for a collection or record");
      return Type.scalar(scalar);
    }
    String document = name.substring(0, marker);
    require(schemas.containsKey(document) || documents.containsKey(document), "unknown schema reference '" + name + "'");
    try {
      Map<String, Object> root = documents.computeIfAbsent(document, this::readSchema);
      require(root.get("openapi") instanceof String version && version.startsWith("3.1."),
          "expected an OpenAPI 3.1 document");
      nesting = 0;
      parts = 0;
      return resolve(root, name.substring(marker + 1), new LinkedHashSet<>());
    } catch (IllegalArgumentException failure) {
      throw new IllegalArgumentException("schema reference '" + name + "': " + failure.getMessage(), failure);
    }
  }

  private Map<String, Object> readSchema(String name) {
    try {
      Map<String, Object> document = RuleYaml.read(schemas.get(name));
      require(document.get("openapi") instanceof String version && version.startsWith("3.1."),
          "expected an OpenAPI 3.1 document");
      return document;
    } catch (IOException error) {
      throw new IllegalArgumentException("cannot read schema '" + name + "'", error);
    }
  }

  private Type resolve(Map<String, Object> root, String pointer, Set<String> references) {
    require(references.add(pointer), "recursive schema reference '" + pointer + "'");
    try {
      require(pointer.isEmpty() || pointer.startsWith("/"), "expected a JSON pointer");
      Object selected = root;
      if (!pointer.isEmpty()) {
        for (String escaped : pointer.substring(1).split("/", -1)) {
          require(!BAD_ESCAPE.matcher(escaped).find(), "invalid JSON pointer escape");
          String key = escaped.replace("~1", "/").replace("~0", "~");
          if (selected instanceof Map<?, ?> object) {
            require(object.containsKey(key), "no schema field '" + key + "'");
            selected = object.get(key);
          } else if (selected instanceof List<?> array) {
            require(key.matches("0|[1-9][0-9]*"), "invalid schema array index '" + key + "'");
            int index;
            try {
              index = Integer.parseInt(key);
            } catch (NumberFormatException failure) {
              throw new IllegalArgumentException("invalid schema array index '" + key + "'", failure);
            }
            require(index < array.size(), "invalid schema array index '" + key + "'");
            selected = array.get(index);
          } else {
            throw new IllegalArgumentException("cannot read schema field '" + key + "'");
          }
        }
      }
      return shape(root, mapping(selected, pointer), references);
    } finally {
      references.remove(pointer);
    }
  }

  private Type shape(Map<String, Object> root, Map<String, Object> schema, Set<String> references) {
    parts++;
    nesting++;
    try {
      require(parts <= MAX_SCHEMA_PARTS, "a reference reads more than " + MAX_SCHEMA_PARTS + " schemas");
      require(nesting <= MAX_SCHEMA_NESTING, "schemas nested more than " + MAX_SCHEMA_NESTING + " levels deep");
      return nestedShape(root, schema, references);
    } finally {
      nesting--;
    }
  }

  private Type nestedShape(Map<String, Object> root, Map<String, Object> schema, Set<String> references) {
    if (schema.containsKey("$ref")) {
      checkKeys(schema, Set.of("$ref"));
      String ref = text(schema.get("$ref"), "$ref");
      require(ref.startsWith("#"), "only local schema references are supported");
      return resolve(root, ref.substring(1), references);
    }

    Object declared = schema.get("type");
    boolean nullable = declared instanceof List<?>;
    String name;
    if (nullable) {
      List<Object> types = sequence(declared, "type");
      require(types.size() == 2 && types.contains("null"), "unsupported union");
      name = text(types.get(types.get(0).equals("null") ? 1 : 0), "type");
    } else {
      name = text(declared, "type");
    }
    Kind kind = kind(name);
    if (kind == ARRAY) {
      checkKeys(schema, Set.of("type", "items"));
      Type item = shape(root, mapping(schema.get("items"), "items"), references);
      return type(kind, nullable, Map.of(), Set.of(), item, List.of(),
          null, null, null, null, true, schema.keySet().equals(Set.of("type", "items")) && !nullable);
    }
    if (kind == OBJECT) {
      checkKeys(schema, Set.of("type", "properties", "required", "additionalProperties"));
      Map<String, Type> fields = new LinkedHashMap<>();
      mapping(schema.get("properties"), "properties").forEach((field, value) ->
          fields.put(field, shape(root, mapping(value, field), references)));
      Set<String> required = new LinkedHashSet<>();
      if (schema.containsKey("required")) {
        for (Object entry : sequence(schema.get("required"), "required")) {
          String field = text(entry, "required property");
          require(fields.containsKey(field), "unknown required field '" + field + "'");
          require(required.add(field), "duplicate required field '" + field + "'");
        }
      }
      String additional = text(schema.getOrDefault("additionalProperties", "true"), "additionalProperties");
      require(Set.of("true", "false").contains(additional), "unsupported additionalProperties");
      return type(kind, nullable, fields, required, null, List.of(),
          null, null, null, null, additional.equals("true"), false);
    }
    if (kind == STRING) {
      checkKeys(schema, Set.of("type", "enum", "minLength", "maxLength"));
      return type(kind, nullable, Map.of(), Set.of(), null,
          schema.containsKey("enum") ? labels(schema.get("enum"), "enum") : List.of(),
          null, null, length(schema, "minLength"), length(schema, "maxLength"), true, false);
    }
    if (kind == BOOLEAN) {
      checkKeys(schema, Set.of("type"));
      return type(kind, nullable, Map.of(), Set.of(), null, List.of(), null, null, null, null, true, false);
    }
    checkKeys(schema, Set.of("type", "minimum", "maximum"));
    return type(kind, nullable, Map.of(), Set.of(), null, List.of(),
        bound(schema, "minimum"), bound(schema, "maximum"), null, null, true, false);
  }

  private static void checkKeys(Map<String, Object> schema, Set<String> supported) {
    for (String key : schema.keySet()) {
      require(ANNOTATIONS.contains(key) || supported.contains(key), "unsupported schema keyword '" + key + "'");
    }
  }

  private static List<String> labels(Object value, String where) {
    List<String> choices = new ArrayList<>();
    for (Object choice : sequence(value, where)) {
      String label = text(choice, where);
      require(!choices.contains(label), "duplicate enumeration label '" + label + "'");
      choices.add(label);
    }
    require(!choices.isEmpty(), "empty enumeration");
    return List.copyOf(choices);
  }

  /** A bound is read as a number of a fact is, at compile, so a bound the kernel cannot read never waits for a run. */
  private static String bound(Map<String, Object> schema, String key) {
    if (!schema.containsKey(key)) return null;
    String value = text(schema.get(key), key);
    require(DECIMAL.matcher(value).matches(), "invalid number " + value);
    Kernel.Rational.parse(value);
    return value;
  }

  private static Integer length(Map<String, Object> schema, String key) {
    if (!schema.containsKey(key)) return null;
    String value = text(schema.get(key), key);
    require(LENGTH.matcher(value).matches(), "invalid " + key + " '" + value + "'");
    try {
      int length = Integer.parseInt(value);
      require(length >= 0, "negative " + key);
      return length;
    } catch (NumberFormatException failure) {
      throw new IllegalArgumentException("invalid " + key + " '" + value + "'", failure);
    }
  }

  private static Kind kind(String name) {
    return switch (name) {
      case "integer" -> INTEGER;
      case "number" -> NUMBER;
      case "string" -> STRING;
      case "boolean" -> BOOLEAN;
      case "array" -> ARRAY;
      case "object" -> OBJECT;
      default -> throw new IllegalArgumentException("unknown type '" + name + "'");
    };
  }

  static Type type(Kind kind, boolean nullable, Map<String, Type> fields, Set<String> required, Type item,
                   List<String> choices, String minimum, String maximum, Integer minLength,
                   Integer maxLength, boolean additionalProperties, boolean streamable) {
    return new Type(kind, nullable, fields, required, item, choices, minimum, maximum, minLength, maxLength,
        additionalProperties, streamable);
  }

  static Type record(Map<String, Kernel.Expr> fields) {
    Map<String, Type> types = new LinkedHashMap<>();
    fields.forEach((key, expression) -> types.put(key, expression.type()));
    return type(OBJECT, false, types, types.keySet(), null, List.of(), null, null, null, null, false, false);
  }

  /** The static type of a conditional admits the shapes of either branch. */
  static Type branches(Type first, Type second) {
    if (first.equals(second)) return first;
    Kind kind = first.kind() == second.kind() ? first.kind() : NUMBER;
    Map<String, Type> fields = new LinkedHashMap<>();
    first.fields().forEach((key, value) -> fields.put(key, branches(value, second.fields().get(key))));
    Set<String> required = new LinkedHashSet<>(first.required());
    required.retainAll(second.required());
    Set<String> labels = new LinkedHashSet<>(first.choices());
    labels.addAll(second.choices());
    List<String> choices = first.choices().isEmpty() || second.choices().isEmpty() ? List.of() : List.copyOf(labels);
    Type item = kind == ARRAY ? branches(first.item(), second.item()) : null;
    return type(kind, first.nullable() || second.nullable(), fields, required, item, choices,
        null, null, null, null, first.additionalProperties() || second.additionalProperties(), false);
  }
}
