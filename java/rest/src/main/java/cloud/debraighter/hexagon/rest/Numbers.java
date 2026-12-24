package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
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

  /** Refuses what cannot be written again, and turns a whole number such as 2.0 or 1e3 into the integer that the contract asks for. */
  static void check(ObjectNode given, Map<String, ObjectNode> known) {
    for (String name : names(given)) {
      JsonNode value = given.get(name);
      if (isBeyond(value)) throw Problem.invalid(name, "has a number of more than " + MOST_DIGITS + " digits");
      ObjectNode declared = known.get(name);
      if (declared != null && value.isBigDecimal() && Resource.type(declared).equals("integer")) integer(given, name, value.decimalValue());
    }
  }

  private static void integer(ObjectNode given, String name, BigDecimal value) {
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
    throw Problem.invalid(name, "is out of range");
  }

  private static boolean isBeyond(JsonNode value) {
    if (value.isBigDecimal()) {
      BigDecimal number = value.decimalValue();
      return number.scale() > MOST_DIGITS || (long) number.precision() - number.scale() > MOST_DIGITS;
    }
    if (value.isBigInteger()) return new BigDecimal(value.bigIntegerValue()).precision() > MOST_DIGITS;
    for (JsonNode part : value) {
      if (isBeyond(part)) return true;
    }
    return false;
  }

  private static List<String> names(ObjectNode given) {
    List<String> names = new ArrayList<>();
    given.fieldNames().forEachRemaining(names::add);
    return names;
  }
}
