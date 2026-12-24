package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.rules.JsonLogicProvider;
import cloud.debraighter.hexagon.rules.Kernel;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The reading of a line of jsonlogic.jsonl and Java's answer to it, shared by the writer and the test. */
final class JsonLogicLines {
  static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS);
  private static final TypeReference<LinkedHashMap<String, Object>> FACTS = new TypeReference<>() {};
  static final String COMPILE = "compile";
  static final String EVALUATE = "evaluate";

  /** An answer: a value as canonical JSON, or the stage of a refusal. */
  record Answer(JsonNode expected, String invalid) {
    boolean isValue() {
      return invalid == null;
    }

    String answerClass() {
      return isValue() ? "value" : invalid;
    }
  }

  private JsonLogicLines() {}

  static Kernel.Type typeOf(String text) {
    boolean nullable = text.endsWith("?");
    Kernel.Kind kind = Kernel.Kind.valueOf(text.replace("?", "").toUpperCase(Locale.ROOT));
    Kernel.Type scalar = Kernel.Type.scalar(kind);
    return new Kernel.Type(kind, nullable, scalar.fields(), scalar.required(), scalar.item(), List.of(), null, null,
        null, null, true, false);
  }

  static Map<String, Kernel.Type> inputsOf(JsonNode row) {
    Map<String, Kernel.Type> inputs = new LinkedHashMap<>();
    row.required("inputs").properties().forEach(entry -> inputs.put(entry.getKey(), typeOf(entry.getValue().asText())));
    return inputs;
  }

  /** The facts of a line, each `{"$number": "n/d"}` as the rational it writes (JSONLOGIC.md J3). */
  static Map<String, Object> factsOf(JsonNode row) {
    Map<String, Object> facts = JSON.convertValue(row.required("facts"), FACTS);
    facts.replaceAll((name, fact) -> fact instanceof Map<?, ?> map && map.get("$number") instanceof String text
        ? rationalOf(text) : fact);
    return facts;
  }

  private static Kernel.Rational rationalOf(String text) {
    String[] parts = text.split("/", -1);
    if (parts.length > 2) throw new IllegalArgumentException("a fact of $number holds more than one /: " + text);
    BigInteger denominator = parts.length == 2 ? new BigInteger(parts[1]) : BigInteger.ONE;
    return new Kernel.Rational(new BigInteger(parts[0]), denominator);
  }

  /** The provider of a line, or null when Java refuses it at compile. */
  static JsonLogicProvider providerOf(JsonNode row) {
    try {
      return new JsonLogicProvider(row.required("document").asText(), inputsOf(row),
          typeOf(row.required("returns").asText()));
    } catch (IllegalArgumentException refused) {
      return null;
    }
  }

  static Answer runOf(JsonLogicProvider provider, JsonNode row) {
    if (provider == null) return new Answer(null, COMPILE);
    try {
      return new Answer(JSON.valueToTree(WriteCompositionAnswers.canonical(provider.run(factsOf(row)))), null);
    } catch (IllegalArgumentException refused) {
      return new Answer(null, EVALUATE);
    }
  }

  static Answer writtenOf(JsonNode row) {
    return row.has("invalid") ? new Answer(null, row.get("invalid").asText()) : new Answer(row.get("expected"), null);
  }
}
