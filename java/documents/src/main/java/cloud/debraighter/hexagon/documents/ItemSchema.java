package cloud.debraighter.hexagon.documents;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the contract says an item holds, read from its JSON Schema: the shape that a definition's paths are checked
 * against, two items to try a definition with, and the item as a document reads it.
 */
final class ItemSchema {
  /** A schema that names itself is followed this deep, then left open. */
  private static final int DEEPEST = 8;
  private static final String DAY = "2026-01-31";
  private static final List<String> CHOICES = List.of("oneOf", "anyOf", "not", "if", "patternProperties");

  private final JsonNode root;
  private final JsonNode item;

  /** @param root the document that a {@code $ref} of the schema points into */
  ItemSchema(JsonNode item, JsonNode root) {
    this.item = item;
    this.root = root;
  }

  /** The schema with its references followed and what {@code allOf} adds laid into it. */
  JsonNode resolved(JsonNode given) {
    JsonNode schema = given;
    for (int i = 0; i < DEEPEST && schema.path("$ref").asText().startsWith("#/"); i++) schema = root.at(schema.path("$ref").asText().substring(1));
    if (!schema.path("allOf").isArray()) return schema;
    ObjectNode merged = schema.deepCopy();
    ObjectNode properties = merged.withObjectProperty("properties");
    for (JsonNode part : schema.path("allOf")) {
      JsonNode added = resolved(part);
      added.path("properties").properties().forEach(property -> properties.set(property.getKey(), property.getValue()));
      added.path("required").forEach(name -> merged.withArray("required").add(name));
      if (!merged.has("type") && added.has("type")) merged.set("type", added.get("type"));
    }
    if (properties.isEmpty()) merged.remove("properties");
    return merged;
  }

  private static boolean is(JsonNode schema, String type) {
    JsonNode types = schema.path("type");
    if (types.isArray()) for (JsonNode one : types) if (one.asText().equals(type)) return true;
    return types.asText().equals(type);
  }

  boolean isList(JsonNode schema) {
    return is(resolved(schema), "array");
  }

  private static boolean isValue(JsonNode schema) {
    return is(schema, "string") || is(schema, "number") || is(schema, "integer") || is(schema, "boolean");
  }

  /** Whether the schema says which members an object holds, so that a path below it can be judged. */
  private static boolean namesMembers(JsonNode schema) {
    boolean others = schema.has("additionalProperties") && !schema.path("additionalProperties").isBoolean();
    return !schema.path("properties").isEmpty() && !others && CHOICES.stream().noneMatch(schema::has);
  }

  /** The shape of the item. Where the contract says nothing certain, every path is taken. */
  Shape shape() {
    return shape(item, DEEPEST);
  }

  private Shape shape(JsonNode given, int depth) {
    JsonNode schema = resolved(given);
    if (depth == 0 || !schema.isObject()) return Shape.OPEN;
    if (is(schema, "array")) {
      JsonNode row = resolved(schema.path("items"));
      return Shape.listOf(shape(row, depth - 1), !isValue(row) && !is(row, "array"));
    }
    if (namesMembers(schema)) {
      Map<String, Shape> members = new LinkedHashMap<>();
      schema.path("properties").properties().forEach(property -> members.put(property.getKey(), shape(property.getValue(), depth - 1)));
      return Shape.of(members);
    }
    return isValue(schema) && !is(schema, "object") && CHOICES.stream().noneMatch(schema::has) ? Shape.VALUE : Shape.OPEN;
  }

  /** Whether the contract says of every part what it holds, so that an item made from it stands for the real ones. */
  boolean isCertain() {
    return isCertain(item, DEEPEST);
  }

  private boolean isCertain(JsonNode given, int depth) {
    JsonNode schema = resolved(given);
    if (depth == 0 || !schema.isObject() || CHOICES.stream().anyMatch(schema::has)) return false;
    if (is(schema, "array")) return isCertain(schema.path("items"), depth - 1);
    if (namesMembers(schema)) {
      for (JsonNode property : schema.path("properties")) if (!isCertain(property, depth - 1)) return false;
      return true;
    }
    return isValue(schema) && !is(schema, "object");
  }

  /** An item that holds every property of the contract, with one row in every list. */
  Map<String, Object> full() {
    return object(resolved(item), true, DEEPEST);
  }

  /** An item that holds only what the contract requires, as {@link #read} completes it. */
  Map<String, Object> least() {
    Map<String, Object> least = object(resolved(item), false, DEEPEST);
    complete(least, item, DEEPEST);
    return least;
  }

  private Map<String, Object> object(JsonNode schema, boolean all, int depth) {
    List<String> required = new ArrayList<>();
    schema.path("required").forEach(name -> required.add(name.asText()));
    Map<String, Object> object = new LinkedHashMap<>();
    schema.path("properties").properties().forEach(property -> {
      JsonNode member = resolved(property.getValue());
      boolean held = all || required.contains(property.getKey()) && !is(member, "null");
      if (held) object.put(property.getKey(), sample(member, all, depth - 1));
    });
    return object;
  }

  private Object sample(JsonNode schema, boolean all, int depth) {
    if (schema.has("const")) return plain(schema.get("const"));
    if (schema.path("enum").isArray() && !schema.path("enum").isEmpty()) return plain(schema.path("enum").get(0));
    if (is(schema, "array")) return all && depth > 0 ? List.of(sample(resolved(schema.path("items")), true, depth - 1)) : List.of();
    if (is(schema, "boolean")) return true;
    if (is(schema, "integer") || is(schema, "number")) return Math.max(1, schema.path("minimum").asDouble(1));
    if (is(schema, "string")) return schema.path("format").asText().startsWith("date") ? DAY : "Text";
    return depth > 0 ? object(schema, all, depth) : new LinkedHashMap<String, Object>();
  }

  private static Object plain(JsonNode value) {
    return value.isNumber() ? (Object) value.asDouble() : value.isBoolean() ? (Object) value.asBoolean() : value.asText();
  }

  /**
   * The item as a document reads it. A property that the contract declares and the item leaves out is held without a
   * value, a list as an empty one and an object with its members, so that a path into it reads nothing instead of failing.
   */
  Map<String, Object> read(Map<String, Object> data) {
    complete(data, item, DEEPEST);
    return data;
  }

  @SuppressWarnings("unchecked") // the item was converted to maps and lists
  private void complete(Object value, JsonNode given, int depth) {
    JsonNode schema = resolved(given);
    if (depth == 0 || !schema.isObject()) return;
    if (value instanceof List<?> rows) {
      for (Object row : rows) complete(row, schema.path("items"), depth - 1);
    } else if (value instanceof Map<?, ?> map) {
      Map<String, Object> object = (Map<String, Object>) map;
      schema.path("properties").properties().forEach(property -> {
        if (object.get(property.getKey()) == null) object.put(property.getKey(), absent(resolved(property.getValue())));
        complete(object.get(property.getKey()), property.getValue(), depth - 1);
      });
    }
  }

  private static Object absent(JsonNode schema) {
    if (is(schema, "array")) return new ArrayList<>();
    return namesMembers(schema) ? new LinkedHashMap<String, Object>() : null;
  }
}
