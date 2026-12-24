package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Nested;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The numbers of a request, before the contract judges them. A few signs of JSON can stand for a number that nothing can handle. */
final class Numbers {
  /** As many digits before or after the point as a rule may use. */
  private static final int MOST_DIGITS = 1000;
  private static final int DIGITS_OF_A_LONG = 19;

  private Numbers() {}

  /**
   * Refuses what cannot be written again, and turns a whole number such as 2.0 or 1e3 into the integer that the
   * contract asks for, also inside a list or an object.
   *
   * @param root what the references of the contract start from
   * @param body whether a number has a place in the body of the request
   */
  static void check(ObjectNode given, Map<String, ObjectNode> known, JsonNode root, boolean body) {
    for (String name : names(given)) {
      JsonNode value = given.get(name);
      String beyond = beyond(value, "/" + escaped(name));
      if (beyond != null) {
        throw invalid(name, body ? beyond : null, "has a number of more than " + MOST_DIGITS + " digits");
      }
      ObjectNode declared = known.get(name);
      if (declared != null && value.isBigDecimal() && Resource.type(declared).equals("integer")) integer(given, name, value.decimalValue(), body);
      if (declared != null && value.isContainerNode()) inside(name, "/" + escaped(name), value, declared, root);
    }
  }

  /** Follows the value and not the contract, so it ends also if a schema refers to itself. */
  private static void inside(String property, String at, JsonNode value, JsonNode declared, JsonNode root) {
    JsonNode schema = Nested.resolved(declared, root);
    if (value instanceof ArrayNode list) {
      for (int i = 0; i < list.size(); i++) {
        JsonNode one = whole(property, at + "/" + i, list.get(i), schema.path("items"), root);
        if (one != list.get(i)) list.set(i, one);
      }
    } else if (value instanceof ObjectNode object) {
      for (String name : names(object)) {
        JsonNode one = whole(property, at + "/" + escaped(name), object.get(name), declared(schema, name), root);
        if (one != object.get(name)) object.set(name, one);
      }
    }
  }

  private static JsonNode declared(JsonNode schema, String name) {
    JsonNode property = schema.path("properties").path(name);
    // A name that is not declared may still match a pattern, which is not asked here.
    return property.isMissingNode() && !schema.has("patternProperties") ? schema.path("additionalProperties") : property;
  }

  /** The value as the contract asks for it. The limits of the contract come after this. */
  private static JsonNode whole(String property, String at, JsonNode value, JsonNode declared, JsonNode root) {
    if (value.isContainerNode()) inside(property, at, value, declared, root);
    if (!value.isNumber() || !Resource.type(Nested.resolved(declared, root)).equals("integer")) return value;
    BigDecimal shortest = value.decimalValue().stripTrailingZeros();
    if (shortest.scale() > 0) return value; // no integer, as the contract will say
    if (shortest.precision() - shortest.scale() <= DIGITS_OF_A_LONG) {
      try {
        return LongNode.valueOf(shortest.longValueExact());
      } catch (ArithmeticException e) {
        // just as far out as one with more digits
      }
    }
    throw Problem.invalid(property, at, "is out of range");
  }

  /** A name as a part of a JSON pointer. */
  static String escaped(String name) {
    return name.replace("~", "~0").replace("/", "~1");
  }

  private static void integer(ObjectNode given, String name, BigDecimal value, boolean body) {
    BigDecimal shortest = value.stripTrailingZeros();
    if (shortest.scale() > 0) return; // no integer, as the contract will say
    if (shortest.precision() - shortest.scale() <= DIGITS_OF_A_LONG) {
      try {
        given.put(name, shortest.longValueExact());
        return;
      } catch (ArithmeticException e) {
        // just as far out as one with more digits
      }
    }
    throw invalid(name, body ? "/" + escaped(name) : null, "is out of range");
  }

  private static Problem invalid(String property, String at, String message) {
    return at == null ? Problem.invalid(property, message) : Problem.invalid(property, at, message);
  }

  /** The place of the first number that is too long, or null. */
  private static String beyond(JsonNode value, String at) {
    if (value instanceof ObjectNode object) {
      for (String name : names(object)) {
        String found = beyond(object.get(name), at + "/" + escaped(name));
        if (found != null) return found;
      }
      return null;
    }
    for (int i = 0; i < value.size(); i++) {
      String found = beyond(value.get(i), at + "/" + i);
      if (found != null) return found;
    }
    return isBeyond(value) ? at : null;
  }

  private static boolean isBeyond(JsonNode value) {
    if (value.isBigDecimal()) {
      BigDecimal number = value.decimalValue();
      return number.scale() > MOST_DIGITS || (long) number.precision() - number.scale() > MOST_DIGITS;
    }
    return value.isBigInteger() && new BigDecimal(value.bigIntegerValue()).precision() > MOST_DIGITS;
  }

  private static List<String> names(ObjectNode given) {
    List<String> names = new ArrayList<>();
    given.fieldNames().forEachRemaining(names::add);
    return names;
  }
}
