package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel.Type;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Whether every value that a contract allows is one that a rule takes. It is asked once at the start, so no
 * value of the wrong form reaches the rule later. What this cannot decide counts as no. The size of a number
 * has its limit elsewhere: a request may hold no longer one than a rule reads, and a rule may still store one.
 */
final class RuleFit {
  private final JsonNode root;
  private final boolean optional;

  private RuleFit(JsonNode root, boolean optional) {
    this.root = root;
    this.optional = optional;
  }

  /** @param root the schema in which the references of the first one can be followed
   * @return what does not fit and where, or null */
  static String problem(JsonNode schema, Type expected, JsonNode root) {
    return problem(schema, expected, root, false);
  }

  /** @param optional whether something else stands in for a whole value that is missing or null */
  static String problem(JsonNode schema, Type expected, JsonNode root, boolean optional) {
    if (!optional && nullable(Nested.resolved(schema, root))) return "may be null, and a rule takes no null for a whole input";
    return new RuleFit(root, optional).problem(schema, expected, "");
  }

  /** The type of the rule has an end, so this has one too, even if the schema refers to itself. */
  private String problem(JsonNode declared, Type expected, String at) {
    JsonNode schema = Nested.resolved(declared, root);
    String where = at.isEmpty() ? "" : " at " + at;
    if (!expected.nullable() && nullable(schema) && !(optional && at.isEmpty())) return "may be null" + where + ", which the rule does not take";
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
      default -> within(saying(declared), schema, expected) ? null : "allows values outside the rule input contract" + where;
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

  /** A schema and those that its references lead to. The limits of each of them hold. */
  private List<JsonNode> saying(JsonNode declared) {
    List<JsonNode> all = new ArrayList<>();
    JsonNode schema = declared;
    while (!schema.isMissingNode() && !all.contains(schema)) {
      all.add(schema);
      schema = schema.path("$ref").asText().startsWith("#/") ? root.at(schema.get("$ref").asText().substring(1)) : MissingNode.getInstance();
    }
    return all;
  }

  static boolean nullable(JsonNode schema) {
    return schema.path("nullable").asBoolean() || schema.path("type").valueStream().anyMatch(one -> one.asText().equals("null"));
  }

  /** @param all what limits the value together, so one of them is enough for each limit of the rule */
  private static boolean within(List<JsonNode> all, JsonNode schema, Type expected) {
    boolean integer = schema.path("type").asText().equals("integer");
    return (expected.choices().isEmpty() || all.stream().anyMatch(one -> chosen(one.path("enum"), expected.choices())))
        && all.stream().anyMatch(one -> bound(one, integer, expected.minimum(), true))
        && all.stream().anyMatch(one -> bound(one, integer, expected.maximum(), false))
        && (expected.minLength() == null || expected.minLength() <= 0
            || all.stream().anyMatch(one -> length(one.path("minLength"), expected.minLength()) >= 0))
        && (expected.maxLength() == null
            || all.stream().anyMatch(one -> whole(one.path("maxLength")) && length(one.get("maxLength"), expected.maxLength()) <= 0));
  }

  /** How a length of the contract compares. One that is no whole number limits no request, so it is none. */
  private static int length(JsonNode length, int expected) {
    return (whole(length) ? length.decimalValue() : BigDecimal.ZERO).compareTo(BigDecimal.valueOf(expected));
  }

  /** Whether a number is whole, also if it is written as 10.0. */
  private static boolean whole(JsonNode number) {
    return number.isNumber() && number.decimalValue().stripTrailingZeros().scale() <= 0;
  }

  private static boolean chosen(JsonNode labels, List<String> choices) {
    return !labels.isEmpty() && labels.valueStream().allMatch(label -> label.isTextual() && choices.contains(label.asText()));
  }

  private static boolean bound(JsonNode schema, boolean integer, String expected, boolean lower) {
    if (expected == null) return true;
    BigDecimal limit = new BigDecimal(expected);
    JsonNode exclusive = schema.path(lower ? "exclusiveMinimum" : "exclusiveMaximum");
    return Stream.of(value(schema.path(lower ? "minimum" : "maximum")), value(exclusive), integer ? next(exclusive, lower) : null)
        .anyMatch(value -> value != null && (lower ? value.compareTo(limit) >= 0 : value.compareTo(limit) <= 0));
  }

  private static BigDecimal value(JsonNode bound) {
    return bound.isNumber() ? bound.decimalValue() : null;
  }

  /** The integer that comes first after a bound that does not count itself, or null. */
  private static BigDecimal next(JsonNode bound, boolean above) {
    if (!bound.isIntegralNumber()) return null;
    return above ? bound.decimalValue().add(BigDecimal.ONE) : bound.decimalValue().subtract(BigDecimal.ONE);
  }
}
