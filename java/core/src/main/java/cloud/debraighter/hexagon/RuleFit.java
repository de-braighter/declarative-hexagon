package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel.Type;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Whether every value that a contract allows is one that a rule takes. It is asked once at the start, so no
 * value of the wrong form reaches the rule later. What this cannot decide counts as no. The size of a number
 * has its limit elsewhere: a request may hold no longer one than a rule reads, and a rule may still store one.
 */
final class RuleFit {
  private static final List<String> LIMITS =
      List.of("minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "minLength", "maxLength", "enum");
  private final JsonNode root;

  private RuleFit(JsonNode root) {
    this.root = root;
  }

  /** @param root the schema in which the references of the first one can be followed
   * @return what does not fit and where, or null */
  static String problem(JsonNode schema, Type expected, JsonNode root) {
    if (nullable(Nested.resolved(schema, root))) return "may be null, and a rule takes no null for a whole input";
    return new RuleFit(root).problem(schema, expected, "");
  }

  /** The type of the rule has an end, so this has one too, even if the schema refers to itself. */
  private String problem(JsonNode declared, Type expected, String at) {
    JsonNode schema = Nested.resolved(declared, root);
    String where = at.isEmpty() ? "" : " at " + at;
    if (!expected.nullable() && nullable(schema)) return "may be null" + where + ", which the rule does not take";
    // The first of several types says nothing about the others.
    String kind = schema.path("type").valueStream().filter(one -> !one.asText().equals("null")).count() > 1 ? "" : Resource.type(schema);
    boolean compatible = switch (expected.kind()) {
      case NUMBER -> kind.equals("number") || kind.equals("integer");
      default -> kind.equals(expected.kind().name().toLowerCase(java.util.Locale.ROOT));
    };
    if (!compatible) {
      return "is " + (kind.isEmpty() ? "of no single type" : "of the type " + kind) + where + ", the rule takes "
          + expected.kind().name().toLowerCase(java.util.Locale.ROOT);
    }
    return switch (expected.kind()) {
      case ARRAY -> !schema.path("items").isObject() || schema.has("prefixItems") ? "says nothing about the entries of its list" + where
          : problem(schema.get("items"), expected.item(), at + "/*");
      case OBJECT -> fields(schema, expected, at, where);
      default -> within(withLimitsOf(declared, schema), expected) ? null : "allows values outside the rule input contract" + where;
    };
  }

  private String fields(JsonNode schema, Type expected, String at, String where) {
    JsonNode properties = schema.path("properties");
    boolean closed = schema.path("additionalProperties").isBoolean() && !schema.path("additionalProperties").asBoolean()
        && schema.path("patternProperties").isEmpty();
    for (String name : expected.required()) {
      if (schema.path("required").valueStream().noneMatch(one -> one.asText().equals(name))) {
        return "does not require " + at + "/" + name + ", which the rule needs";
      }
    }
    for (Map.Entry<String, Type> field : expected.fields().entrySet()) {
      JsonNode property = properties.get(field.getKey());
      String place = at + "/" + field.getKey();
      if (property == null) {
        if (!closed) return "says nothing about " + place + ", which the rule reads";
        continue; // It is never there, and the rule does not require it.
      }
      String problem = problem(property, field.getValue(), place);
      if (problem != null) return problem;
    }
    if (expected.additionalProperties()) return null;
    if (!closed) return "allows fields" + where + " that the rule does not know";
    for (var property : properties.properties()) {
      if (!expected.fields().containsKey(property.getKey())) return "has the field " + at + "/" + property.getKey() + ", which the rule does not know";
    }
    return null;
  }

  /** A limit beside a reference holds as well as those that the reference leads to. */
  private static JsonNode withLimitsOf(JsonNode declared, JsonNode schema) {
    if (declared == schema || !(schema.deepCopy() instanceof ObjectNode both)) return schema;
    LIMITS.stream().filter(declared::has).forEach(word -> both.set(word, declared.get(word)));
    return both;
  }

  private static boolean nullable(JsonNode schema) {
    return schema.path("nullable").asBoolean() || schema.path("type").valueStream().anyMatch(one -> one.asText().equals("null"));
  }

  private static boolean within(JsonNode schema, Type expected) {
    if (!expected.choices().isEmpty() && (!schema.path("enum").isArray()
        || schema.path("enum").isEmpty()
        || !schema.path("enum").valueStream().allMatch(label -> label.isTextual()
            && expected.choices().contains(label.asText())))) {
      return false;
    }
    if (!bound(schema, "minimum", "exclusiveMinimum", expected.minimum(), true)
        || !bound(schema, "maximum", "exclusiveMaximum", expected.maximum(), false)) {
      return false;
    }
    if (expected.minLength() != null && schema.path("minLength").asInt(0) < expected.minLength()) return false;
    return expected.maxLength() == null
        || schema.has("maxLength") && schema.path("maxLength").asInt() <= expected.maxLength();
  }

  private static boolean bound(JsonNode schema, String inclusive, String exclusive, String expected, boolean lower) {
    if (expected == null) return true;
    BigDecimal limit = new BigDecimal(expected);
    return Stream.of(schema.path(inclusive), schema.path(exclusive))
        .filter(JsonNode::isNumber).anyMatch(value ->
            lower ? value.decimalValue().compareTo(limit) >= 0 : value.decimalValue().compareTo(limit) <= 0)
        || schema.path("type").asText().equals("integer") && next(schema.path(exclusive), lower) != null
            && (lower ? next(schema.path(exclusive), true).compareTo(limit) >= 0 : next(schema.path(exclusive), false).compareTo(limit) <= 0);
  }

  /** The integer that comes first after a bound that does not count itself, or null. */
  private static BigDecimal next(JsonNode bound, boolean above) {
    if (!bound.isIntegralNumber()) return null;
    return above ? bound.decimalValue().add(BigDecimal.ONE) : bound.decimalValue().subtract(BigDecimal.ONE);
  }
}
