package cloud.debraighter.hexagon.rules;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import io.github.jamsesso.jsonlogic.JsonLogic;
import io.github.jamsesso.jsonlogic.JsonLogicException;
import io.github.jamsesso.jsonlogic.ast.JsonLogicParser;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * An explicitly configured external JsonLogic formula. The Java library supplies its own arithmetic.
 * Inputs and results cross the checked, exact YAML value boundary.
 */
public final class JsonLogicProvider {
  // Built-in pure operators of json-logic-java 1.1.0. "log" writes to the process console.
  private static final Set<String> OPERATORS = Set.of(
      "var", "+", "-", "*", "/", "%", "min", "max", ">", ">=", "<", "<=",
      "if", "?:", "==", "!=", "===", "!==", "!", "!!", "and", "or",
      "map", "filter", "reduce", "all", "some", "none", "merge", "in",
      "cat", "substr", "missing", "missing_some");
  private static final String BYTE_ORDER_MARK = "\uFEFF";
  private static final BigDecimal MAX_SAFE_INTEGER = new BigDecimal("9007199254740991");

  private final String document;
  private final Map<String, Kernel.Type> inputs;
  private final Kernel.Type returns;
  private final JsonLogic engine = new JsonLogic();

  public JsonLogicProvider(String document, Map<String, Kernel.Type> inputs, Kernel.Type returns) {
    this.document = Objects.requireNonNull(document, "JsonLogic document");
    this.inputs = Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
    this.returns = Objects.requireNonNull(returns, "JsonLogic result contract");
    this.inputs.values().forEach(JsonLogicProvider::checkScalar);
    checkScalar(returns);
    validateDocument(document);
  }

  public static JsonLogicProvider load(Path file, Map<String, Kernel.Type> inputs, Kernel.Type returns) throws IOException {
    return new JsonLogicProvider(Files.readString(file), inputs, returns);
  }

  public String document() {
    return document;
  }

  public Map<String, Kernel.Type> inputs() {
    return inputs;
  }

  public Kernel.Type returns() {
    return returns;
  }

  /** An evaluation failure is an error. No other rule is selected in response. */
  public Object run(Map<String, ?> facts) {
    Map<String, Object> data = Kernel.bind(inputs, facts);
    data.replaceAll((name, value) -> inputValue(value));
    Object result = evaluated(data);
    if (result instanceof Number number) {
      if (!Double.isFinite(number.doubleValue())) {
        throw new IllegalArgumentException("JsonLogic result must be finite");
      }
      safeNumber(new BigDecimal(number.toString()));
    }
    if (result instanceof Iterable<?> || result instanceof Map<?, ?>) {
      // A mapping of a reduce can hold itself, which Kernel.value would never finish reading.
      throw new IllegalArgumentException("JsonLogic result must be a scalar");
    }
    return Kernel.complete(returns, Kernel.value(result));
  }

  /**
   * The library's answer. Every failure of the library is one refusal (JSONLOGIC.md Q4): its own exceptions, and
   * those of Java that it lets pass, such as a NullPointerException of {@code cat} on null, an index out of bounds
   * of {@code substr}, or the stack's end on a mapping that holds itself.
   */
  private Object evaluated(Map<String, Object> data) {
    try {
      return engine.apply(document, data);
    } catch (JsonLogicException | RuntimeException | StackOverflowError error) {
      throw new IllegalArgumentException("JsonLogic evaluation failed", error);
    }
  }

  private static void checkScalar(Kernel.Type type) {
    if (type.kind() == Kernel.Kind.ARRAY || type.kind() == Kernel.Kind.OBJECT) {
      throw new IllegalArgumentException("JsonLogic provider requires scalar contracts");
    }
  }

  private static Object inputValue(Object value) {
    if (value instanceof Kernel.Rational number) {
      try {
        return safeNumber(number.decimalExact());
      } catch (ArithmeticException error) {
        throw new IllegalArgumentException("JsonLogic input requires a terminating decimal", error);
      }
    }
    return value;
  }

  private static double safeNumber(BigDecimal value) {
    double converted = value.doubleValue();
    if (!Double.isFinite(converted) || BigDecimal.valueOf(converted).compareTo(value) != 0
        || (value.stripTrailingZeros().scale() <= 0 && value.abs().compareTo(MAX_SAFE_INTEGER) > 0)) {
      throw new IllegalArgumentException("JsonLogic number is outside its safe decimal boundary");
    }
    return converted;
  }

  private static void validateDocument(String document) {
    // Gson's reader skips a leading byte order mark, which JSONLOGIC.md 3.1 refuses (finding G1).
    if (document.startsWith(BYTE_ORDER_MARK)) {
      throw new IllegalArgumentException("Invalid JsonLogic document: a byte order mark");
    }
    try (JsonReader reader = new JsonReader(new StringReader(document))) {
      reader.setStrictness(Strictness.STRICT);
      validateValue(reader);
      if (reader.peek() != JsonToken.END_DOCUMENT) {
        throw new IllegalArgumentException("Unexpected data after JsonLogic document");
      }
      JsonLogicParser.parse(document);
    } catch (IOException | JsonLogicException error) {
      throw new IllegalArgumentException("Invalid JsonLogic document", error);
    }
  }

  private static int validateValue(JsonReader reader) throws IOException {
    return switch (reader.peek()) {
      case BEGIN_OBJECT -> {
        reader.beginObject();
        if (!reader.hasNext()) throw new IllegalArgumentException("Expected a JsonLogic operator");
        String operator = reader.nextName();
        if (!OPERATORS.contains(operator)) {
          throw new IllegalArgumentException("Unsupported JsonLogic operator: " + operator);
        }
        checkArguments(operator, validateValue(reader));
        if (reader.hasNext()) {
          throw new IllegalArgumentException("JsonLogic operators must have exactly one key");
        }
        reader.endObject();
        yield 1;
      }
      case BEGIN_ARRAY -> {
        reader.beginArray();
        int count = 0;
        while (reader.hasNext()) {
          validateValue(reader);
          count++;
        }
        reader.endArray();
        yield count;
      }
      case NUMBER -> {
        safeNumber(new BigDecimal(reader.nextString()));
        yield 1;
      }
      case STRING, BOOLEAN, NULL -> {
        reader.skipValue();
        yield 1;
      }
      default -> throw new IllegalArgumentException("Expected a JsonLogic value");
    };
  }

  private static void checkArguments(String operator, int count) {
    boolean valid = switch (operator) {
      case "==", "!=", "===", "!==", "map", "filter", "all", "some", "none" -> count == 2;
      case "substr" -> count == 2 || count == 3;
      case "reduce" -> count == 3;
      case "and", "or" -> count >= 1;
      case "missing_some" -> count >= 2;
      case "var" -> count <= 2;
      default -> true;
    };
    if (!valid) throw new IllegalArgumentException("Invalid argument count for JsonLogic operator: " + operator);
  }
}
