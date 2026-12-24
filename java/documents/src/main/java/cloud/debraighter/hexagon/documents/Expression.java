package cloud.debraighter.hexagon.documents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An expression of a definition: a path into the data, a number or a 'string', and comparisons of them, with a
 * closing "| format". This is the core of the language of a definition. Arithmetic and functions are read, so that their
 * refusal names them, but never computed: a rule computes a value, and the document shows it.
 */
sealed interface Expression {
  record Literal(Object value) implements Expression {}

  record Path(String path) implements Expression {}

  record Binary(String operator, Expression left, Expression right) implements Expression {}

  record Call(String function, List<Expression> arguments) implements Expression {}

  /** An expression with the format that follows its bar, or null. */
  record Formatted(Expression expression, String format) {}

  /** The data that a path reads: the item, and around it what encloses it, such as the document around a row. */
  record Scope(Map<String, Object> values, Scope parent) {}

  List<String> FORMATS = List.of("text", "number", "int", "money", "percent", "date");
  Map<String, Integer> LEVELS = Map.of("==", 1, "!=", 1, "<", 1, ">", 1, "<=", 1, ">=", 1, "+", 2, "-", 2, "*", 3, "/", 3);
  int COMPARISON = 1;
  /** The signs of an expression that a refusal of its depth still shows. */
  int MOST_SHOWN = 40;
  /** The deepest that brackets, calls and signs may nest, the same in every implementation, so none fails at the depth of its own stack. */
  int MOST_NESTED = 100;
  Pattern TOKEN = Pattern.compile("'[^']*'|\\d+(?:\\.\\d+)?|[\\p{L}_][\\p{L}\\d_.]*|[<>=!]=|[-+*/()<>,|]|[^" + Values.SPACE + "]");

  /** Reads "expression | format" of the core. What computes a value is refused. */
  static Formatted read(String source) {
    Formatted formatted = new Parser(source).formatted();
    if (computes(formatted.expression())) {
      throw new IllegalArgumentException("expression \"" + source + "\": the core computes no value, so the data must hold it");
    }
    return formatted;
  }

  /** A negative number is read as 0 - n; it computes nothing. */
  private static boolean negativeLiteral(Expression expression) {
    return expression instanceof Binary binary && binary.operator().equals("-")
        && binary.left() instanceof Literal zero && Double.valueOf(0).equals(zero.value()) && binary.right() instanceof Literal;
  }

  private static boolean computes(Expression expression) {
    if (expression instanceof Call) return true;
    if (!(expression instanceof Binary binary) || negativeLiteral(expression)) return false;
    return LEVELS.get(binary.operator()) != COMPARISON || computes(binary.left()) || computes(binary.right());
  }

  /** The value of the expression in the scope: a text, a Double, a Boolean, a list, a map, or null where the data holds none. */
  static Object evaluate(Expression expression, Scope scope) {
    return switch (expression) {
      case Literal literal -> literal.value();
      case Path path -> lookup(path.path(), scope);
      case Binary binary when negativeLiteral(binary) -> -number(evaluate(binary.right(), scope), binary.right());
      case Binary binary -> compare(binary, evaluate(binary.left(), scope), evaluate(binary.right(), scope));
      case Call call -> throw new IllegalStateException("read refuses a call: " + call.function());
    };
  }

  private static Object compare(Binary binary, Object left, Object right) {
    String operator = binary.operator();
    if (operator.equals("==")) return same(left, right);
    if (operator.equals("!=")) return !same(left, right);
    if (left instanceof String l && right instanceof String r) return ordered(operator, l.compareTo(r), 0);
    // Compared as numbers, not by Double.compare, which sets -0 below 0.
    return ordered(operator, number(left, binary.left()), number(right, binary.right()));
  }

  private static boolean ordered(String operator, double left, double right) {
    return switch (operator) {
      case "<" -> left < right;
      case ">" -> left > right;
      case "<=" -> left <= right;
      default -> left >= right;
    };
  }

  /** Two values are the same when their kind and their value are, as the reference compares them. */
  private static boolean same(Object left, Object right) {
    if (left instanceof Number l && right instanceof Number r) return l.doubleValue() == r.doubleValue();
    return left instanceof String || left instanceof Boolean ? left.equals(right) : left == right;
  }

  private static double number(Object value, Expression source) {
    if (value instanceof Number number) return number.doubleValue();
    throw new IllegalArgumentException("\"" + shown(source) + "\" is not a number: " + Values.json(value));
  }

  static String shown(Expression expression) {
    return switch (expression) {
      case Literal literal -> Values.text(literal.value());
      case Path path -> path.path();
      case Call call -> call.function() + "(…)";
      case Binary binary -> shown(binary.left()) + " " + binary.operator() + " " + shown(binary.right());
    };
  }

  private static Object lookup(String path, Scope scope) {
    String[] names = path.split("\\.", -1);
    Scope holder = scope;
    while (holder != null && !holder.values().containsKey(names[0])) holder = holder.parent();
    if (holder == null) throw new IllegalArgumentException("\"" + path + "\" is not in the data");
    Object value = holder.values().get(names[0]);
    for (int i = 1; i < names.length; i++) {
      if (!(value instanceof Map<?, ?> map) || !map.containsKey(names[i])) throw new IllegalArgumentException("\"" + path + "\" is not in the data");
      value = map.get(names[i]);
    }
    return value;
  }

  /** The paths that an expression reads, in the order it names them. */
  static List<String> paths(Expression expression) {
    return switch (expression) {
      case Path path -> List.of(path.path());
      case Binary binary -> java.util.stream.Stream.concat(paths(binary.left()).stream(), paths(binary.right()).stream()).toList();
      case Literal literal -> List.of();
      case Call call -> call.arguments().stream().flatMap(argument -> paths(argument).stream()).toList();
    };
  }

  /** The rows of a list. A row that is no object stands under the name "value". */
  static List<Map<String, Object>> rows(Object value, String name) {
    if (!(value instanceof List<?> list)) throw new IllegalArgumentException("\"" + name + "\" is not a list");
    List<Map<String, Object>> rows = new ArrayList<>();
    for (Object row : list) rows.add(row instanceof Map<?, ?> map ? Values.object(map) : java.util.Collections.singletonMap("value", row));
    return rows;
  }

  /** The grammar of the whole language, which the builder for Node.js also computes, so that a document that computes is refused as that, not as a typing mistake. */
  final class Parser {
    private final String source;
    private final List<String> tokens = new ArrayList<>();
    private int next;
    private int depth;

    Parser(String source) {
      this.source = source;
      Matcher matcher = TOKEN.matcher(source);
      while (matcher.find()) tokens.add(matcher.group());
    }

    Formatted formatted() {
      Expression expression = binary(COMPARISON);
      String format = null;
      if ("|".equals(token())) {
        format = next + 1 < tokens.size() ? tokens.get(next + 1) : "undefined";
        if (!FORMATS.contains(format)) {
          throw new IllegalArgumentException("expression \"" + source + "\": format \"" + format + "\" is unknown, allowed: " + String.join(", ", FORMATS));
        }
        next += 2;
      }
      if (next < tokens.size()) throw unexpected();
      return new Formatted(expression, format);
    }

    private String token() {
      return next < tokens.size() ? tokens.get(next) : null;
    }

    private IllegalArgumentException unexpected() {
      return new IllegalArgumentException("expression \"" + source + "\": unexpected " + (token() == null ? "end" : token()));
    }

    private void take(String expected) {
      if (!expected.equals(token())) throw unexpected();
      next++;
    }

    private Expression binary(int least) {
      Expression left = primary();
      while (true) {
        String operator = token();
        int level = operator == null ? 0 : LEVELS.getOrDefault(operator, 0);
        if (level < least) return left;
        next++;
        left = new Binary(operator, left, binary(level + 1));
      }
    }

    /** Reads a value, a bracket, a sign or a call, and counts how deep it stands in others. */
    private Expression primary() {
      depth++;
      if (depth > MOST_NESTED) {
        throw new IllegalArgumentException("expression \"" + (source.length() > MOST_SHOWN ? source.substring(0, MOST_SHOWN) + "…" : source) + "\": nested too deep");
      }
      Expression primary = primaryAt();
      depth--;
      return primary;
    }

    private Expression primaryAt() {
      String token = token();
      if (token == null) throw unexpected();
      next++;
      if (token.equals("(")) {
        Expression inner = binary(COMPARISON);
        take(")");
        return inner;
      }
      if (token.equals("-")) return new Binary("-", new Literal(0.0), primary());
      if (token.startsWith("'") && token.length() > 1) return new Literal(token.substring(1, token.length() - 1));
      if (token.charAt(0) >= '0' && token.charAt(0) <= '9') return new Literal(Double.valueOf(token));
      if (!Character.isLetter(token.codePointAt(0)) && token.charAt(0) != '_') {
        next--;
        throw unexpected();
      }
      if (!"(".equals(token())) return new Path(token);
      next++;
      List<Expression> arguments = new ArrayList<>(List.of(binary(COMPARISON)));
      while (",".equals(token())) {
        next++;
        arguments.add(binary(COMPARISON));
      }
      take(")");
      return new Call(token, arguments);
    }
  }
}
