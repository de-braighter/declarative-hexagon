package cloud.debraighter.hexagon.rules;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/** The portable value semantics and checked expression model for both execution paths. */
public final class Kernel {
  private static final int MAX_REPETITIONS = 600;
  private static final int MAX_DECIMAL_PLACES = 18;
  /** More days than lie between the first and the last date, so that a larger number is refused at once. */
  private static final int MAX_DAYS = 4_000_000;
  /** A date with a year of four digits. The form `date` of a contract lets no later year pass. */
  private static final java.util.regex.Pattern DATE_TEXT = java.util.regex.Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
  /** The most digits before or after the point of a number, so that a fact such as 1E+999999999 is refused. */
  private static final int MAX_DIGITS = 1000;
  /** The most digits of the numerator and of the denominator of any number that an operation yields (BOUNDS.md, W1). */
  static final int MAX_NUMBER_DIGITS = 10_000;
  private static final BigInteger NUMBER_LIMIT = BigInteger.TEN.pow(MAX_NUMBER_DIGITS);
  private static final String BEYOND_DIGITS = "number beyond " + MAX_NUMBER_DIGITS + " digits";
  private static final java.util.regex.Pattern ZERO_TEXT =
      java.util.regex.Pattern.compile("[+-]?(0+(\\.0*)?|\\.0+)([eE][+-]?[0-9]+)?");

  private Kernel() {}

  public enum Kind { INTEGER, NUMBER, BOOLEAN, STRING, ARRAY, OBJECT }

  /** Reduced exact rational numbers, including values without a terminating decimal expansion. */
  public record Rational(BigInteger numerator, BigInteger denominator) implements Comparable<Rational> {
    public Rational {
      require(denominator.signum() != 0, "division by zero");
      if (denominator.signum() < 0) {
        numerator = numerator.negate();
        denominator = denominator.negate();
      }
      BigInteger divisor = numerator.gcd(denominator);
      numerator = numerator.divide(divisor);
      denominator = denominator.divide(divisor);
      // A comparison with 10^10000 counts the digits without writing the number out.
      require(numerator.abs().compareTo(NUMBER_LIMIT) < 0 && denominator.compareTo(NUMBER_LIMIT) < 0, BEYOND_DIGITS);
    }

    public static Rational parse(String text) {
      // A zero is exempt from the bound, so it must never expand its exponent, nor fail on one beyond an int (F2).
      if (ZERO_TEXT.matcher(text).matches()) return new Rational(BigInteger.ZERO, BigInteger.ONE);
      BigDecimal decimal;
      try {
        decimal = new BigDecimal(text);
      } catch (NumberFormatException error) {
        throw new IllegalArgumentException("invalid number " + text, error);
      }
      int scale = decimal.scale();
      require(scale <= MAX_DIGITS && (long) decimal.precision() - scale <= MAX_DIGITS,
          "number beyond " + MAX_DIGITS + " digits");
      BigInteger units = decimal.unscaledValue();
      return scale >= 0 ? new Rational(units, BigInteger.TEN.pow(scale))
          : new Rational(units.multiply(BigInteger.TEN.pow(-scale)), BigInteger.ONE);
    }

    public boolean isInteger() {
      return denominator.equals(BigInteger.ONE);
    }

    @Override
    public int compareTo(Rational other) {
      return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
    }

    public Rational add(Rational other) {
      return new Rational(numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
          denominator.multiply(other.denominator));
    }

    public Rational negate() {
      return new Rational(numerator.negate(), denominator);
    }

    public Rational multiply(Rational other) {
      return new Rational(numerator.multiply(other.numerator), denominator.multiply(other.denominator));
    }

    public Rational divide(Rational other) {
      return new Rational(numerator.multiply(other.denominator), denominator.multiply(other.numerator));
    }

    public Rational power(Rational exponent) {
      int count = boundedInteger(exponent, -MAX_REPETITIONS, MAX_REPETITIONS, "invalid power");
      require(numerator.signum() != 0 || count > 0, "undefined power");
      // A power that must pass the bound is refused before it is computed: a base of d digits is at least 10^(d-1).
      require(!isSurelyBeyond(numerator, count) && !isSurelyBeyond(denominator, count), BEYOND_DIGITS);
      return count >= 0 ? new Rational(numerator.pow(count), denominator.pow(count))
          : new Rational(denominator.pow(-count), numerator.pow(-count));
    }

    private static boolean isSurelyBeyond(BigInteger part, int count) {
      return (long) (part.abs().toString().length() - 1) * Math.abs(count) >= MAX_NUMBER_DIGITS;
    }

    public Rational round(int places, String mode) {
      require(places >= 0 && places <= MAX_DECIMAL_PLACES, "invalid decimal places");
      require(mode.equals("HALF_UP") || mode.equals("HALF_EVEN"), "invalid rounding mode");
      BigInteger scale = BigInteger.TEN.pow(places);
      BigInteger[] parts = numerator.abs().multiply(scale).divideAndRemainder(denominator);
      int tie = parts[1].shiftLeft(1).compareTo(denominator);
      BigInteger units = parts[0];
      if (tie > 0 || tie == 0 && (mode.equals("HALF_UP") || units.testBit(0))) {
        units = units.add(BigInteger.ONE);
      }
      return new Rational(numerator.signum() < 0 ? units.negate() : units, scale);
    }

    @Override
    public String toString() {
      return isInteger() ? numerator.toString() : numerator + "/" + denominator;
    }

    public BigDecimal decimalExact() {
      return new BigDecimal(numerator).divide(new BigDecimal(denominator));
    }
  }

  /** A value shape and the supported constraints from its declared contract. */
  public record Type(
      Kind kind, boolean nullable, Map<String, Type> fields, Set<String> required, Type item,
      List<String> choices, String minimum, String maximum, Integer minLength, Integer maxLength,
      boolean additionalProperties, boolean streamable) {
    public Type {
      Objects.requireNonNull(kind);
      fields = immutableMap(fields);
      required = required == null ? Set.of()
          // In the order of the file, so the first problem of two is the same one at every start.
          : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(required));
      choices = choices == null ? List.of() : List.copyOf(choices);
    }

    public static Type scalar(Kind kind) {
      return new Type(kind, false, Map.of(), Set.of(), null, List.of(), null, null, null, null, true, false);
    }

    public boolean sameShape(Type other) {
      if (other == null) return false;
      if ((kind == Kind.INTEGER || kind == Kind.NUMBER) && (other.kind == Kind.INTEGER || other.kind == Kind.NUMBER)) {
        return true;
      }
      if (kind != other.kind) return false;
      if (kind == Kind.ARRAY) return item.sameShape(other.item);
      if (kind == Kind.OBJECT) {
        return fields.keySet().equals(other.fields.keySet())
            && fields.entrySet().stream().allMatch(entry -> entry.getValue().sameShape(other.fields.get(entry.getKey())));
      }
      return true;
    }

    public void validate(Object value) {
      if (value == null) {
        require(nullable, "expected " + kind.name().toLowerCase(java.util.Locale.ROOT));
        return;
      }
      switch (kind) {
        case INTEGER, NUMBER -> validateNumber(value);
        case BOOLEAN -> require(value instanceof Boolean, "expected boolean");
        case STRING -> validateString(value);
        case ARRAY -> {
          require(value instanceof List<?>, "expected array");
          list(value).forEach(item::validate);
        }
        case OBJECT -> validateObject(value);
      }
    }

    private void validateNumber(Object value) {
      require(value instanceof Rational, "expected number");
      Rational number = rational(value);
      require(kind != Kind.INTEGER || number.isInteger(), "expected integer");
      require(minimum == null || number.compareTo(Rational.parse(minimum)) >= 0, "number below minimum");
      require(maximum == null || number.compareTo(Rational.parse(maximum)) <= 0, "number above maximum");
    }

    private void validateString(Object value) {
      require(value instanceof String, "expected string");
      String text = (String) value;
      require(choices.isEmpty() || choices.contains(text), "expected one of " + choices);
      int length = text.codePointCount(0, text.length());
      require(minLength == null || length >= minLength, "string below minLength");
      require(maxLength == null || length <= maxLength, "string above maxLength");
    }

    private void validateObject(Object value) {
      require(value instanceof Map<?, ?>, "expected object");
      Map<?, ?> object = object(value);
      require(object.keySet().containsAll(required), "missing required field");
      require(additionalProperties || fields.keySet().containsAll(object.keySet()), "unexpected field");
      fields.forEach((key, field) -> {
        if (object.containsKey(key)) field.validate(object.get(key));
      });
    }
  }

  /** Expression tree after parsing and type checking. Tokens are data. */
  public record Expr(String op, Type type, String token, List<Expr> args, Map<String, Expr> fields) {
    public Expr {
      Objects.requireNonNull(op);
      Objects.requireNonNull(type);
      args = args == null ? List.of() : List.copyOf(args);
      fields = immutableMap(fields);
    }
  }

  /** A rule executes all ordered definitions and then returns one value. */
  public record Plan(
      String name, Map<String, Type> inputs, Type returns, Expr guard, Map<String, Expr> derives,
      Expr body, Expr finish) {
    public Plan {
      Objects.requireNonNull(name);
      inputs = immutableMap(inputs);
      derives = immutableMap(derives);
      Objects.requireNonNull(body);
    }

    public Object run(Map<String, ?> facts) {
      Map<String, Object> scope = bind(inputs, facts);
      require(guard == null || bool(evaluate(guard, scope)), "outside domain");
      derives.forEach((name, expression) -> scope.put(name, evaluate(expression, scope)));
      return finish(evaluate(body, scope));
    }

    private Object finish(Object result) {
      return complete(returns, finish == null ? result : evaluate(finish, record("acc", result)));
    }

    /**
     * An eligible array fold may consume independently validated pages of one ordered delivery.
     * The accumulator and invariant inputs remain in the rule's value domain.
     */
    public boolean streamable() {
      if (guard != null || !derives.isEmpty() || !body.op().equals("fold")) return false;
      Expr source = body.args().get(0);
      Expr seed = body.args().get(1);
      return source.op().equals("ref") && source.type().kind() == Kind.ARRAY
          && inputs.containsKey(source.token()) && inputs.get(source.token()).streamable() && literalSeed(seed);
    }

    public Object batches(Iterable<? extends Map<String, ?>> pages) {
      require(streamable(), "expected a streamable array fold");
      Expr source = body.args().get(0);
      Expr seed = body.args().get(1);
      return finish(Kernel.batches(inputs, source.token(), evaluate(seed, Map.of()), pages, (context, acc, item) -> {
        Map<String, Object> scope = new LinkedHashMap<>(context);
        scope.put("acc", acc);
        scope.put("item", item);
        return evaluate(body.args().get(2), scope);
      }));
    }

    /** Advance an exact checkpoint. A null checkpoint starts at the declared seed. */
    public String advance(String checkpoint, Map<String, ?> page) {
      require(streamable(), "expected a streamable array fold");
      Expr source = body.args().get(0);
      return Kernel.advance(identity(), inputs, source.token(), evaluate(body.args().get(1), Map.of()),
          checkpoint, page, (context, acc, item) -> {
            Map<String, Object> scope = new LinkedHashMap<>(context);
            scope.put("acc", acc);
            scope.put("item", item);
            return evaluate(body.args().get(2), scope);
          });
    }

    public Object finishCheckpoint(String checkpoint) {
      require(streamable(), "expected a streamable array fold");
      return finish(checkpointValue(identity(), checkpoint));
    }

    public String advanceEncoded(String checkpoint, String page) {
      return advance(checkpoint, ExactValues.decodeMap(page));
    }

    public String finishEncodedCheckpoint(String checkpoint) {
      return ExactValues.encode(finishCheckpoint(checkpoint));
    }

    /** Both execution paths bind checkpoints to the same compiled policy and contracts. */
    public String identity() {
      return digest(record("name", name, "inputs", typeMap(inputs), "returns", typeValue(returns),
          "guard", exprValue(guard), "derives", exprMap(derives), "body", exprValue(body),
          "finish", exprValue(finish)));
    }
  }

  @FunctionalInterface
  public interface Step {
    Object apply(Map<String, Object> context, Object acc, Object item);
  }

  /** Shared execution of an eligible fold over chunks; the rule completes the final accumulator. */
  public static Object batches(Map<String, Type> inputs, String source, Object seed,
      Iterable<? extends Map<String, ?>> pages, Step step) {
    require(inputs.containsKey(source) && inputs.get(source).streamable(), "expected a streamable array fold");
    Object state = seed;
    Map<String, Object> fixed = null;
    for (Map<String, ?> page : pages) {
      Map<String, Object> scope = bind(inputs, page);
      Object rows = scope.remove(source);
      Map<String, Object> context = immutableMap(scope);
      require(fixed == null || fixed.equals(context), "changed context");
      fixed = context;
      state = fold(rows, state, (acc, item) -> step.apply(context, acc, item));
    }
    require(fixed != null, "provide at least one delivery");
    return state;
  }

  /** Resumable counterpart to batches. A checkpoint includes the exact context and accumulator. */
  public static String advance(String identity, Map<String, Type> inputs, String source, Object seed,
      String checkpoint, Map<String, ?> page, Step step) {
    require(inputs.containsKey(source) && inputs.get(source).streamable(), "expected a streamable array fold");
    Map<String, Object> scope = bind(inputs, page);
    Object rows = scope.remove(source);
    Map<String, Object> context = immutableMap(scope);
    Object state = seed;
    if (checkpoint != null) {
      Map<?, ?> saved = checkpoint(identity, checkpoint);
      require(context.equals(saved.get("context")), "changed context");
      state = saved.get("state");
    }
    Object result = fold(rows, state, (acc, item) -> step.apply(context, acc, item));
    return ExactValues.encode(record("identity", identity, "context", context, "state", result));
  }

  public static Object checkpointValue(String identity, String checkpoint) {
    return checkpoint(identity, checkpoint).get("state");
  }

  private static Map<?, ?> checkpoint(String identity, String checkpoint) {
    require(checkpoint != null, "provide at least one delivery");
    Map<?, ?> saved = object(ExactValues.decode(checkpoint));
    require(saved.keySet().equals(Set.of("identity", "context", "state")) &&
        Objects.equals(saved.get("identity"), identity), "checkpoint belongs to another rule");
    return saved;
  }

  private static Object typeValue(Type type) {
    if (type == null) return null;
    return record("kind", type.kind().name(), "nullable", type.nullable(), "fields", typeMap(type.fields()),
        "required", type.required().stream().sorted().toList(), "item", typeValue(type.item()),
        "choices", type.choices(), "minimum", type.minimum(), "maximum", type.maximum(),
        "minLength", type.minLength(), "maxLength", type.maxLength(),
        "additionalProperties", type.additionalProperties(), "streamable", type.streamable());
  }

  private static Object typeMap(Map<String, Type> types) {
    Map<String, Object> values = new LinkedHashMap<>();
    types.forEach((key, type) -> values.put(key, typeValue(type)));
    return values;
  }

  private static Object exprValue(Expr expr) {
    if (expr == null) return null;
    return record("op", expr.op(), "type", typeValue(expr.type()), "token", expr.token(),
        "args", expr.args().stream().map(Kernel::exprValue).toList(), "fields", exprMap(expr.fields()));
  }

  private static Object exprMap(Map<String, Expr> exprs) {
    Map<String, Object> values = new LinkedHashMap<>();
    exprs.forEach((key, expr) -> values.put(key, exprValue(expr)));
    // Ordered definitions are significant even though the value encoding sorts map keys.
    return record("order", new ArrayList<>(exprs.keySet()), "expressions", values);
  }

  private static String digest(Object value) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest(ExactValues.encode(value).getBytes(StandardCharsets.US_ASCII)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  private static boolean literalSeed(Expr expr) {
    return switch (expr.op()) {
      case "number", "boolean", "string", "empty" -> true;
      case "record" -> expr.fields().values().stream().allMatch(Kernel::literalSeed);
      default -> false;
    };
  }

  public static Map<String, Object> bind(Map<String, Type> inputs, Map<String, ?> facts) {
    require(facts != null && inputs.keySet().equals(facts.keySet()), "expected exactly these inputs: " + inputs.keySet());
    Map<String, Object> scope = new LinkedHashMap<>();
    inputs.forEach((name, type) -> {
      try {
        Object normalized = value(facts.get(name));
        type.validate(normalized);
        scope.put(name, normalized);
      } catch (IllegalArgumentException error) {
        throw new IllegalArgumentException(name + ": " + error.getMessage(), error);
      }
    });
    return scope;
  }

  public static Object complete(Type returns, Object result) {
    if (returns != null) returns.validate(result);
    return result;
  }

  public static Object evaluate(Expr expr, Map<String, Object> scope) {
    List<Expr> args = expr.args();
    return switch (expr.op()) {
      case "number" -> number(expr.token());
      case "string" -> expr.token();
      case "boolean" -> Boolean.parseBoolean(expr.token());
      case "empty" -> List.of();
      case "ref" -> reference(scope, expr.token());
      case "template" -> template(() -> evaluate(args.get(0), scope), argument -> evaluate(args.get(1), Map.of("x", argument)));
      case "field", "has", "isNull" -> apply(expr.op(), evaluate(args.get(0), scope), expr.token());
      case "if" -> evaluate(args.get(bool(evaluate(args.get(0), scope)) ? 1 : 2), scope);
      case "and" -> bool(evaluate(args.get(0), scope)) && bool(evaluate(args.get(1), scope));
      case "or" -> bool(evaluate(args.get(0), scope)) || bool(evaluate(args.get(1), scope));
      case "record" -> {
        Map<String, Object> fields = new LinkedHashMap<>();
        expr.fields().forEach((name, expression) -> fields.put(name, evaluate(expression, scope)));
        yield immutableMap(fields);
      }
      case "fold" -> {
        Object source = evaluate(args.get(0), scope);
        Object seed = evaluate(args.get(1), scope);
        Map<String, Object> local = new LinkedHashMap<>(scope);
        yield fold(source, seed, (acc, item) -> {
          local.put("acc", acc);
          if (source instanceof List<?>) local.put("item", item);
          return evaluate(args.get(2), local);
        });
      }
      default -> apply(expr.op(), args.stream().map(arg -> evaluate(arg, scope)).toArray());
    };
  }

  public static Object number(String text) {
    return Rational.parse(text);
  }

  public static boolean bool(Object value) {
    require(value instanceof Boolean, "expected boolean");
    return (Boolean) value;
  }

  /** Normalize data at the decision boundary. Null and absent members remain distinct. */
  public static Object value(Object value) {
    if (value == null || value instanceof Boolean || value instanceof String || value instanceof Rational) return value;
    if (value instanceof Number number) return number(number.toString());
    if (value instanceof List<?> list) {
      List<Object> elements = new ArrayList<>(list.size());
      list.forEach(element -> elements.add(value(element)));
      return Collections.unmodifiableList(elements);
    }
    if (value instanceof Map<?, ?> map) {
      Map<String, Object> fields = new LinkedHashMap<>();
      map.forEach((key, element) -> {
        require(key instanceof String, "expected string field name");
        fields.put((String) key, value(element));
      });
      return immutableMap(fields);
    }
    throw new IllegalArgumentException("expected JSON data");
  }

  private static Object reference(Map<String, Object> scope, String name) {
    require(scope.containsKey(name), "undefined reference " + name);
    Object value = scope.get(name);
    return value instanceof Argument argument ? argument.get() : value;
  }

  /** The argument of a template call: evaluated at most once, and only when the body reads it (BOUNDS.md, W3). */
  public static final class Argument implements Supplier<Object> {
    private final Supplier<Object> evaluation;
    private Object value;
    private boolean evaluated;

    Argument(Supplier<Object> evaluation) {
      this.evaluation = evaluation;
    }

    @Override
    public Object get() {
      if (!evaluated) {
        value = evaluation.get();
        evaluated = true;
      }
      return value;
    }
  }

  /** A template call: the body sees its argument through one evaluation of it. */
  public static Object template(Supplier<Object> argument, Function<Supplier<Object>, Object> body) {
    return body.apply(new Argument(argument));
  }

  public static Object apply(String op, Object... args) {
    return switch (op) {
      case "+" -> rational(args[0]).add(rational(args[1]));
      case "-" -> rational(args[0]).add(rational(args[1]).negate());
      case "*" -> rational(args[0]).multiply(rational(args[1]));
      case "/" -> rational(args[0]).divide(rational(args[1]));
      case "**" -> rational(args[0]).power(rational(args[1]));
      case "neg" -> rational(args[0]).negate();
      case "<" -> compare(args) < 0;
      case "<=" -> compare(args) <= 0;
      case ">" -> compare(args) > 0;
      case ">=" -> compare(args) >= 0;
      case "==" -> Objects.equals(args[0], args[1]);
      case "!=" -> !Objects.equals(args[0], args[1]);
      case "not" -> !bool(args[0]);
      case "round" -> rational(args[0]).round(
          boundedInteger(rational(args[1]), 0, MAX_DECIMAL_PLACES, "invalid decimal places"), text(args[2]));
      case "utf16Length" -> number(Integer.toString(text(args[0]).length()));
      case "field", "has", "isNull" -> field(op, object(args[0]), text(args[1]));
      case "append" -> {
        List<Object> result = new ArrayList<>(list(args[0]));
        result.add(args[1]);
        yield Collections.unmodifiableList(result);
      }
      case "daysBetween" -> number(Long.toString(ChronoUnit.DAYS.between(date(args[0]), date(args[1]))));
      case "plusDays" -> plusDays(date(args[0]),
          boundedInteger(rational(args[1]), -MAX_DAYS, MAX_DAYS, "invalid number of days"));
      default -> throw new IllegalArgumentException("unknown operation " + op);
    };
  }

  /** Refuses a text that is no date, where a contract stores one. */
  static void requireDate(Object value) {
    date(value);
  }

  private static LocalDate date(Object value) {
    String text = text(value);
    require(DATE_TEXT.matcher(text).matches(), "expected a date");
    try {
      return LocalDate.parse(text);
    } catch (DateTimeException failure) {
      throw new IllegalArgumentException("expected a date", failure);
    }
  }

  private static String plusDays(LocalDate date, int days) {
    String later = date.plusDays(days).toString();
    require(DATE_TEXT.matcher(later).matches(), "date beyond the years 0 to 9999");
    return later;
  }

  private static int compare(Object[] args) {
    return rational(args[0]).compareTo(rational(args[1]));
  }

  private static Object field(String op, Map<?, ?> object, String name) {
    if (op.equals("has")) return object.containsKey(name);
    require(object.containsKey(name), "absent field " + name);
    Object value = object.get(name);
    if (op.equals("isNull")) return value == null;
    require(value != null, "null field " + name);
    return value;
  }

  public static Object fold(Object source, Object seed, BiFunction<Object, Object, Object> step) {
    Object acc = seed;
    if (source instanceof List<?> items) {
      for (Object item : items) acc = step.apply(acc, item);
    } else {
      int count = boundedInteger(rational(source), 0, MAX_REPETITIONS, "invalid fold count");
      for (int i = 0; i < count; i++) acc = step.apply(acc, null);
    }
    return acc;
  }

  public static Map<String, Object> record(Object... keyValuePairs) {
    require(keyValuePairs.length % 2 == 0, "expected field and value pairs");
    Map<String, Object> fields = new LinkedHashMap<>();
    for (int i = 0; i < keyValuePairs.length; i += 2) {
      String key = text(keyValuePairs[i]);
      require(!fields.containsKey(key), "duplicate field " + key);
      fields.put(key, keyValuePairs[i + 1]);
    }
    return immutableMap(fields);
  }

  @SafeVarargs
  public static <V> Map<String, V> orderedEntries(Map.Entry<String, V>... entries) {
    Map<String, V> values = new LinkedHashMap<>();
    for (var entry : entries) values.put(entry.getKey(), entry.getValue());
    return immutableMap(values);
  }

  private static Rational rational(Object value) {
    require(value instanceof Rational, "expected number");
    return (Rational) value;
  }

  private static String text(Object value) {
    require(value instanceof String, "expected string");
    return (String) value;
  }

  private static Map<?, ?> object(Object value) {
    require(value instanceof Map<?, ?>, "expected object");
    return (Map<?, ?>) value;
  }

  private static List<?> list(Object value) {
    require(value instanceof List<?>, "expected array");
    return (List<?>) value;
  }

  private static int boundedInteger(Rational value, int minimum, int maximum, String error) {
    require(value.isInteger() && value.numerator().compareTo(BigInteger.valueOf(minimum)) >= 0
        && value.numerator().compareTo(BigInteger.valueOf(maximum)) <= 0, error);
    return value.numerator().intValueExact();
  }

  private static <K, V> Map<K, V> immutableMap(Map<K, V> map) {
    return map == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(map));
  }

  private static void require(boolean condition, String error) {
    if (!condition) throw new IllegalArgumentException(error);
  }
}
