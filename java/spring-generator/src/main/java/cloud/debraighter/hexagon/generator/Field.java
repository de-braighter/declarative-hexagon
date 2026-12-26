package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * A property of an item or a message, or a query parameter, as it appears in Java.
 *
 * @param type the Java type
 * @param enumeration whether the type is an enum generated for this property
 */
record Field(String name, String type, boolean enumeration, boolean required, boolean readOnly, JsonNode schema) {
  /** What says nothing about the values, or is taken care of elsewhere. */
  private static final Set<String> SILENT = Set.of(
      "type", "description", "title", "example", "examples", "default", "readOnly", "deprecated", "enum", "$comment");
  private static final Set<String> UNUSABLE =
      Set.of("clone", "finalize", "getClass", "hashCode", "notify", "notifyAll", "toString", "wait");
  private static final Set<String> NUMBER_FORMATS = Set.of("int32", "int64", "float", "double");

  /** @param enumType the name for an enum, or null if the values stay strings */
  static Field of(String where, String name, JsonNode schema, boolean required, String enumType, List<String> problems) {
    if (!Names.valid(name) || UNUSABLE.contains(name)) {
      problems.add(where + ": '" + name + "' cannot be the name of a record component in Java");
    }
    boolean enumeration = enumType != null && !schema.path("enum").isEmpty() && Resource.type(schema).equals("string");
    String type = enumeration ? enumType : switch (Resource.type(schema)) {
      case "string" -> "String";
      case "integer" -> "Long";
      case "number" -> "BigDecimal";
      case "boolean" -> "Boolean";
      default -> {
        problems.add(where + ": '" + name + "' is not a string, integer, number or boolean");
        yield "Object";
      }
    };
    Field field = new Field(name, type, enumeration, required, schema.path("readOnly").asBoolean(), schema);
    field.check(where, problems);
    return field;
  }

  /** A rule of the contract that would silently disappear from the code is reported instead. */
  private void check(String where, List<String> problems) {
    Set<String> known = switch (type) {
      case "String" -> Set.of("minLength", "maxLength", "pattern", "format");
      case "Long", "BigDecimal" -> Set.of("minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "format");
      default -> Set.of();
    };
    schema.fieldNames().forEachRemaining(keyword -> {
      if (!SILENT.contains(keyword) && !known.contains(keyword)) {
        problems.add(where + ": the generator has no Java for '" + keyword + "' of '" + name + "'");
      }
    });
    if (!type.equals("String") && !enumeration && schema.has("enum")) {
      problems.add(where + ": the generator has no Java for the enum of '" + name + "', which is not a string");
    }
    String format = schema.path("format").asText();
    if (type.equals("String") ? !Set.of("", "email").contains(format) : !format.isEmpty() && !NUMBER_FORMATS.contains(format)) {
      problems.add(where + ": the generator has no Java for the format '" + format + "' of '" + name + "'");
    }
  }

  /**
   * The bounds of a text's length as a pattern, since JSON Schema counts code points and {@code @Size} counts UTF-16
   * units: a {@code .} of Java's regular expressions takes one code point. The words stay those of {@code @Size}.
   */
  private String lengthRule() {
    int shortest = schema.path("minLength").asInt(0);
    String longest = schema.has("maxLength") ? String.valueOf(schema.path("maxLength").asInt()) : "";
    String words = "size must be between " + shortest + " and " + (longest.isEmpty() ? Integer.MAX_VALUE : longest);
    return "@Pattern(regexp = " + Names.string("(?s).{" + shortest + "," + longest + "}") + ", message = " + Names.string(words) + ")";
  }

  /** The rules of the contract as annotations of Jakarta Validation, each followed by a space. */
  String rules() {
    List<String> rules = new ArrayList<>();
    if (schema.has("minLength") || schema.has("maxLength")) rules.add(lengthRule());
    if (type.equals("String") && schema.has("enum")) {
      String values = StreamSupport.stream(schema.path("enum").spliterator(), false)
          .map(value -> Pattern.compile("[A-Za-z0-9_-]+").matcher(value.asText()).matches() ? value.asText() : Pattern.quote(value.asText()))
          .collect(Collectors.joining("|"));
      rules.add("@Pattern(regexp = " + Names.string(values) + ")");
    }
    if (schema.has("pattern")) {
      // A pattern of the contract may match anywhere, one of Jakarta Validation has to match everything.
      rules.add("@Pattern(regexp = " + Names.string("(?s).*(?:" + schema.path("pattern").asText() + ").*") + ")");
    }
    if (type.equals("String") && schema.path("format").asText().equals("email")) rules.add("@Email");
    boolean integer = type.equals("Long");
    for (String bound : List.of("minimum", "maximum")) {
      if (!schema.has(bound)) continue;
      BigDecimal limit = schema.path(bound).decimalValue();
      boolean whole = integer && limit.stripTrailingZeros().scale() <= 0 && limit.toBigInteger().bitLength() < 64;
      String value = whole ? limit.toBigInteger().toString() : limit.toPlainString();
      String name = bound.equals("minimum") ? "Min" : "Max";
      rules.add(whole ? "@" + name + "(" + value + (value.length() > 9 ? "L" : "") + ")" : "@Decimal" + name + "(\"" + value + "\")");
    }
    for (String bound : List.of("exclusiveMinimum", "exclusiveMaximum")) {
      if (!schema.has(bound)) continue;
      rules.add("@Decimal" + (bound.equals("exclusiveMinimum") ? "Min" : "Max")
          + "(value = \"" + schema.path(bound).asText() + "\", inclusive = false)");
    }
    return rules.stream().map(rule -> rule + " ").collect(Collectors.joining());
  }
}
