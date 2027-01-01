package cloud.debraighter.hexagon.rules;

import java.math.BigDecimal;

/** A required scalar result and the storage contract it must satisfy. Uses only the JDK. */
public record RuleOutput(String path, Kernel.Type target, boolean isDate) {
  // The DECfloat storage and JDBC numeric conversion used by the default SQL adapters.
  private static final int DECIMAL_STORAGE_LIMIT = 100_000;
  public RuleOutput {
    segments(path);
    if (target == null || target.nullable() || target.kind() == Kernel.Kind.ARRAY || target.kind() == Kernel.Kind.OBJECT) {
      throw new IllegalArgumentException("expected a non-null scalar output contract");
    }
  }

  public RuleOutput(String path, Kernel.Type target) {
    this(path, target, false);
  }

  /** Resolve the selected result contract before running the rule. Every path member must be required. */
  public static Kernel.Type selectType(Kernel.Type result, String path) {
    Kernel.Type selected = result;
    for (String segment : segments(path)) {
      if (selected.nullable() || selected.kind() != Kernel.Kind.OBJECT || !selected.required().contains(segment)) {
        throw new IllegalArgumentException("expected required result path '" + path + "'");
      }
      selected = selected.fields().get(segment);
      if (selected == null) throw new IllegalArgumentException("unknown result path '" + path + "'");
    }
    if (selected.nullable()) throw new IllegalArgumentException("expected non-null result path '" + path + "'");
    return selected;
  }

  /** Read an output from the rule value. The root selector is '$'. */
  public static Object select(Object result, String path) {
    Object selected = result;
    for (String segment : segments(path)) {
      selected = Kernel.apply("field", selected, segment);
    }
    return selected;
  }

  /** Check target constraints and convert without rounding or truncation. */
  public Object convert(Object result) {
    Object selected = select(result, path);
    target.validate(selected);
    if (isDate) Kernel.requireDate(selected);
    try {
      return switch (target.kind()) {
        case INTEGER -> ((Kernel.Rational) selected).numerator().longValueExact();
        case NUMBER -> storageDecimal((Kernel.Rational) selected);
        case STRING, BOOLEAN -> selected;
        default -> throw new IllegalArgumentException("expected a scalar output");
      };
    } catch (ArithmeticException error) {
      throw new IllegalArgumentException("result '" + path + "' cannot be represented exactly as " + target.kind(), error);
    }
  }

  private static BigDecimal storageDecimal(Kernel.Rational number) {
    BigDecimal decimal = number.decimalExact();
    if (decimal.precision() > DECIMAL_STORAGE_LIMIT || decimal.scale() > DECIMAL_STORAGE_LIMIT) {
      throw new IllegalArgumentException("result exceeds the SQL decimal storage range");
    }
    return decimal;
  }

  private static String[] segments(String path) {
    if ("$".equals(path)) return new String[0];
    if (path == null || !path.matches("[^.]+(\\.[^.]+)*")) {
      throw new IllegalArgumentException("invalid result path '" + path + "'");
    }
    return path.split("\\.");
  }
}
