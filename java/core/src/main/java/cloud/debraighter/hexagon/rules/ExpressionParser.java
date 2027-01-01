package cloud.debraighter.hexagon.rules;

import static cloud.debraighter.hexagon.rules.Kernel.Kind.*;
import static cloud.debraighter.hexagon.rules.RuleYaml.require;

import cloud.debraighter.hexagon.rules.Kernel.Expr;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Parses the closed expression syntax and checks operands before they reach the runtime. */
final class ExpressionParser {
  private static final Set<String> KEYWORDS = Set.of("if", "else", "and", "or", "not", "true", "false");
  private static final Set<String> FUNCTIONS = Set.of("round", "has", "isNull", "append", "utf16Length");
  private static final Set<String> DATE_FUNCTIONS = Set.of("daysBetween", "plusDays");
  private static final Type NUMBER_TYPE = Type.scalar(NUMBER);
  private static final Type BOOL_TYPE = Type.scalar(BOOLEAN);
  private static final Type STRING_TYPE = Type.scalar(STRING);
  /** The most levels of one expression text, as BOUNDS.md defines them (W2). */
  static final int MAX_DEPTH = 200;
  private static final String DEEPER = "expression deeper than " + MAX_DEPTH + " levels";
  private static final String ARGUMENT = "x";
  private final List<Token> tokens;
  private final Map<String, Expr> scope;
  private final Map<String, String> templates;
  /** Inside a template's body, the depth of the call's argument, which x stands for; 1 elsewhere. */
  private final int argumentDepth;
  private int position;
  private int nesting;
  private int last;
  private int argumentReads;

  private enum Tag { NAME, NUMBER, STRING, SYMBOL, END }
  private record Token(Tag tag, String text) {}

  private ExpressionParser(String text, Map<String, Expr> scope, Map<String, String> templates, int argumentDepth,
      int nesting) {
    tokens = lex(text);
    this.scope = scope;
    this.templates = templates;
    this.argumentDepth = argumentDepth;
    this.nesting = nesting;
  }

  /** An expression with the depth of its text and how often it reads x. */
  private record Parsed(Expr expr, int depth, int argumentReads) {}

  static void checkName(String name) {
    require(name.matches("[A-Za-z_][A-Za-z0-9_]*") && !KEYWORDS.contains(name)
        && !FUNCTIONS.contains(name) && !Set.of("acc", "item").contains(name),
        "invalid name '" + name + "'");
  }

  static Expr parse(String text, Map<String, Expr> scope, Map<String, String> templates) {
    return parsed(text, scope, templates, 1, 0).expr();
  }

  private static Parsed parsed(String text, Map<String, Expr> scope, Map<String, String> templates, int argumentDepth,
      int nesting) {
    try {
      ExpressionParser parser = new ExpressionParser(text, scope, templates, argumentDepth, nesting);
      Expr value = parser.conditional();
      require(parser.peek().tag == Tag.END, "unexpected token '" + parser.peek().text + "'");
      return new Parsed(value, parser.last, parser.argumentReads);
    } catch (IllegalArgumentException failure) {
      throw new IllegalArgumentException("invalid expression '" + text + "': " + failure.getMessage(), failure);
    }
  }

  /** Records the depth of the form just read, and refuses it past the bound (BOUNDS.md, W2). */
  private void measure(int depth) {
    require(depth <= MAX_DEPTH, DEEPER);
    last = depth;
  }

  // Each level adds at least one to the depth of the whole text, so a nesting past the bound refuses the text
  // early, before the stack can overflow.
  private Expr descend(Supplier<Expr> read) {
    nesting++;
    require(nesting <= MAX_DEPTH, DEEPER);
    Expr value = read.get();
    nesting--;
    return value;
  }

  private Expr conditional() {
    Expr yes = disjunction();
    if (!take("if")) return yes;
    int yesDepth = last;
    Expr test = disjunction();
    int testDepth = last;
    expect("else");
    Expr no = descend(this::conditional);
    measure(1 + Math.max(Math.max(yesDepth, testDepth), last));
    require(test.type().kind() == BOOLEAN && yes.type().sameShape(no.type()), "incompatible conditional branches");
    return expression("if", RuleTypes.branches(yes.type(), no.type()), null, test, yes, no);
  }

  private Expr disjunction() {
    Expr left = conjunction();
    int depth = last;
    while (take("or")) {
      left = booleanPair("or", left, conjunction());
      depth = 1 + Math.max(depth, last);
      measure(depth);
    }
    return left;
  }

  private Expr conjunction() {
    Expr left = negation();
    int depth = last;
    while (take("and")) {
      left = booleanPair("and", left, negation());
      depth = 1 + Math.max(depth, last);
      measure(depth);
    }
    return left;
  }

  private Expr negation() {
    if (!take("not")) return comparison();
    Expr argument = descend(this::negation);
    measure(last + 1);
    require(argument.type().kind() == BOOLEAN, "not requires boolean");
    return expression("not", BOOL_TYPE, null, argument);
  }

  private Expr comparison() {
    Expr left = addition();
    String op = peek().text;
    if (peek().tag != Tag.SYMBOL || !Set.of("<", "<=", ">", ">=", "==", "!=").contains(op)) return left;
    int leftDepth = last;
    position++;
    Expr right = addition();
    measure(1 + Math.max(leftDepth, last));
    if (op.equals("==") || op.equals("!=")) {
      require(left.type().sameShape(right.type()) && scalar(left.type()), "invalid equality");
      checkLabel(left, right);
      checkLabel(right, left);
    } else {
      require(numeric(left.type()) && numeric(right.type()), "ordering requires numbers");
    }
    return expression(op, BOOL_TYPE, null, left, right);
  }

  private static boolean scalar(Type type) {
    return numeric(type) || type.kind() == STRING || type.kind() == BOOLEAN;
  }

  private static boolean numeric(Type type) {
    return type.kind() == NUMBER || type.kind() == INTEGER;
  }

  private static void checkLabel(Expr typed, Expr literal) {
    if (literal.op().equals("string") && !typed.type().choices().isEmpty()) {
      require(typed.type().choices().contains(literal.token()), "invalid enumeration label '" + literal.token() + "'");
    }
  }

  private Expr addition() {
    Expr left = multiplication();
    int depth = last;
    while (matches("+") || matches("-")) {
      String op = next().text;
      left = arithmetic(op, left, multiplication());
      depth = 1 + Math.max(depth, last);
      measure(depth);
    }
    return left;
  }

  private Expr multiplication() {
    Expr left = signed();
    int depth = last;
    while (matches("*") || matches("/")) {
      String op = next().text;
      left = arithmetic(op, left, signed());
      depth = 1 + Math.max(depth, last);
      measure(depth);
    }
    return left;
  }

  private Expr signed() {
    if (take("-")) {
      Expr value = descend(this::signed);
      require(numeric(value.type()), "expected a number");
      measure(last + 1);
      return expression("neg", NUMBER_TYPE, null, value);
    }
    if (take("+")) {
      Expr value = descend(this::signed);
      require(numeric(value.type()), "expected a number");
      measure(last + 1);
      return value;
    }
    return power();
  }

  private Expr power() {
    Expr base = field();
    if (!take("**")) return base;
    int baseDepth = last;
    Expr exponent = descend(this::signed);
    measure(1 + Math.max(baseDepth, last));
    return arithmetic("**", base, exponent);
  }

  private Expr field() {
    Expr owner = primary();
    while (take(".")) {
      Token field = next();
      require(field.tag == Tag.NAME && !KEYWORDS.contains(field.text), "expected a field name");
      require(owner.type().kind() == OBJECT, "expected an object");
      Type type = owner.type().fields().get(field.text);
      require(type != null, "unknown field '" + field.text + "'");
      owner = expression("field", type, field.text, owner);
      measure(last + 1);
    }
    return owner;
  }

  private Expr primary() {
    if (take("(")) {
      Expr child = descend(this::conditional);
      expect(")");
      measure(last + 1);
      return child;
    }
    Token token = next();
    if (token.tag == Tag.NUMBER || token.tag == Tag.STRING) measure(1);
    if (token.tag == Tag.NUMBER) return expression("number", NUMBER_TYPE, token.text);
    if (token.tag == Tag.STRING) return expression("string", STRING_TYPE, token.text);
    require(token.tag == Tag.NAME, "expected an expression");
    if (token.text.equals("true") || token.text.equals("false")) {
      measure(1);
      return expression("boolean", BOOL_TYPE, token.text);
    }
    if (take("(")) return call(token.text);
    Expr value = scope.get(token.text);
    require(value != null, "unknown input or binding '" + token.text + "'");
    if (token.text.equals(ARGUMENT)) argumentReads++;
    // Inside a template's body, x has the depth of the call's argument (BOUNDS.md, W2).
    measure(argumentDepth);
    return value;
  }

  private Expr call(String name) {
    if (name.equals("round")) return rounding();
    Expr argument = descend(this::conditional);
    if (name.equals("append")) {
      int listDepth = last;
      expect(",");
      Expr item = descend(this::conditional);
      expect(")");
      measure(1 + Math.max(listDepth, last));
      require(argument.type().kind() == ARRAY && argument.type().item().sameShape(item.type()), "incompatible element");
      return expression("append", argument.type(), null, argument, item);
    }
    // A template of this name came first, from a time before the operation.
    if (DATE_FUNCTIONS.contains(name) && !templates.containsKey(name)) return dateCall(name, argument);
    expect(")");
    if (name.equals("has") || name.equals("isNull")) {
      measure(last + 1);
      return presence(name, argument);
    }
    if (name.equals("utf16Length")) {
      measure(last + 1);
      require(argument.type().kind() == STRING, "expected text");
      return expression(name, NUMBER_TYPE, null, argument);
    }
    return template(name, argument);
  }

  /** The days from a date to another, or the date some days after one. */
  private Expr dateCall(String name, Expr date) {
    int dateDepth = last;
    expect(",");
    Expr other = descend(this::conditional);
    expect(")");
    measure(1 + Math.max(dateDepth, last));
    require(date.type().kind() == STRING, "expected a date");
    if (name.equals("daysBetween")) {
      require(other.type().kind() == STRING, "expected a date");
      return expression(name, NUMBER_TYPE, null, date, other);
    }
    require(numeric(other.type()), "expected a number of days");
    return expression(name, STRING_TYPE, null, date, other);
  }

  /** has or isNull of a field; of a template call whose body is a field, inside the body. */
  private static Expr presence(String name, Expr argument) {
    if (argument.op().equals("template")) {
      return expression("template", BOOL_TYPE, argument.token(), argument.args().get(0),
          presence(name, argument.args().get(1)));
    }
    require(argument.op().equals("field"), "expected a field");
    return expression(name, BOOL_TYPE, argument.token(), argument.args().getFirst());
  }

  // A body that reads x once at most is written out with the argument in place of x, as before; a body that reads
  // it more often reads one evaluation of it (BOUNDS.md, W3).
  private Expr template(String name, Expr argument) {
    require(templates.containsKey(name), "unknown template or operation '" + name + "'");
    String body = templates.get(name);
    int depth = last;
    // A template sees only its own argument. It cannot invoke another template.
    // A field keeps its last step in the body, so has(x) and isNull(x) still see a field there.
    boolean field = argument.op().equals("field");
    Expr evaluated = field ? argument.args().get(0) : argument;
    Expr standIn = expression("ref", evaluated.type(), ARGUMENT);
    if (field) standIn = expression("field", argument.type(), argument.token(), standIn);
    Parsed once = parsed(body, Map.of(ARGUMENT, standIn), Map.of(), depth, nesting + 1);
    measure(1 + Math.max(depth, once.depth()));
    if (once.argumentReads() <= 1) return parsed(body, Map.of(ARGUMENT, argument), Map.of(), depth, nesting + 1).expr();
    return expression("template", once.expr().type(), name, evaluated, once.expr());
  }

  private Expr rounding() {
    Expr value = descend(this::conditional);
    int depth = last + 1;
    require(numeric(value.type()), "round requires a number");
    expect(",");
    Token places = next();
    require(places.tag == Tag.NUMBER && places.text.matches("[0-9]+"), "expected 0 to 18 decimal places");
    int digits;
    try {
      digits = Integer.parseInt(places.text);
    } catch (NumberFormatException failure) {
      throw new IllegalArgumentException("expected 0 to 18 decimal places", failure);
    }
    require(digits <= 18, "expected 0 to 18 decimal places");
    expect(",");
    Token mode = next();
    require(mode.tag == Tag.NAME && Set.of("HALF_UP", "HALF_EVEN").contains(mode.text), "expected HALF_UP or HALF_EVEN");
    expect(")");
    measure(depth);
    return expression("round", NUMBER_TYPE, null, value,
        expression("number", NUMBER_TYPE, Integer.toString(digits)), expression("string", STRING_TYPE, mode.text));
  }

  private static Expr booleanPair(String op, Expr left, Expr right) {
    require(left.type().kind() == BOOLEAN && right.type().kind() == BOOLEAN, op + " requires booleans");
    return expression(op, BOOL_TYPE, null, left, right);
  }

  private static Expr arithmetic(String op, Expr left, Expr right) {
    require(numeric(left.type()) && numeric(right.type()), "expected numbers");
    return expression(op, NUMBER_TYPE, null, left, right);
  }

  static Expr expression(String op, Type type, String token, Expr... args) {
    return new Expr(op, type, token, List.of(args), Map.of());
  }

  private Token peek() {
    return tokens.get(position);
  }

  private Token next() {
    Token token = peek();
    if (token.tag != Tag.END) position++;
    return token;
  }

  private boolean matches(String text) {
    Token token = peek();
    return (token.tag == Tag.NAME || token.tag == Tag.SYMBOL) && token.text.equals(text);
  }

  private boolean take(String text) {
    if (!matches(text)) return false;
    position++;
    return true;
  }

  private void expect(String text) {
    require(take(text), "expected '" + text + "'");
  }

  /** The lexer accepts decimal literals, names, quoted text and the expression punctuation only. */
  private static List<Token> lex(String source) {
    List<Token> result = new ArrayList<>();
    int index = 0;
    while (index < source.length()) {
      char ch = source.charAt(index);
      if (Character.isWhitespace(ch)) {
        index++;
      } else if (asciiDigit(ch)) {
        int start = index++;
        while (index < source.length() && asciiDigit(source.charAt(index))) index++;
        if (index + 1 < source.length() && source.charAt(index) == '.' && asciiDigit(source.charAt(index + 1))) {
          index += 2;
          while (index < source.length() && asciiDigit(source.charAt(index))) index++;
        }
        result.add(new Token(Tag.NUMBER, source.substring(start, index)));
      } else if (nameStart(ch)) {
        int start = index++;
        while (index < source.length() && (nameStart(source.charAt(index)) || asciiDigit(source.charAt(index)))) index++;
        result.add(new Token(Tag.NAME, source.substring(start, index)));
      } else if (ch == '\'' || ch == '"') {
        Quoted quoted = quoted(source, index);
        result.add(new Token(Tag.STRING, quoted.value));
        index = quoted.end;
      } else if (index + 1 < source.length() && Set.of("**", "<=", ">=", "==", "!=")
          .contains(source.substring(index, index + 2))) {
        result.add(new Token(Tag.SYMBOL, source.substring(index, index + 2)));
        index += 2;
      } else {
        require("()+-*/,<>.".indexOf(ch) >= 0, "unexpected character '" + ch + "'");
        result.add(new Token(Tag.SYMBOL, Character.toString(ch)));
        index++;
      }
    }
    result.add(new Token(Tag.END, ""));
    return result;
  }

  private static boolean asciiDigit(char ch) {
    return ch >= '0' && ch <= '9';
  }

  private static boolean nameStart(char ch) {
    return ch == '_' || ch >= 'a' && ch <= 'z' || ch >= 'A' && ch <= 'Z';
  }

  private record Quoted(String value, int end) {}

  private static Quoted quoted(String source, int start) {
    char quote = source.charAt(start);
    StringBuilder value = new StringBuilder();
    int index = start + 1;
    while (index < source.length()) {
      char ch = source.charAt(index++);
      if (ch == quote) return new Quoted(value.toString(), index);
      require(ch != '\n' && ch != '\r', "newline in string literal");
      if (ch != '\\') {
        value.append(ch);
        continue;
      }
      require(index < source.length(), "unfinished escape");
      char escaped = source.charAt(index++);
      switch (escaped) {
        case '\\', '\'', '"' -> value.append(escaped);
        case 'n' -> value.append('\n');
        case 'r' -> value.append('\r');
        case 't' -> value.append('\t');
        case 'b' -> value.append('\b');
        case 'f' -> value.append('\f');
        case 'a' -> value.append((char) 7);
        case 'v' -> value.append((char) 11);
        case 'x', 'u', 'U' -> {
          int digits = escaped == 'x' ? 2 : escaped == 'u' ? 4 : 8;
          require(index + digits <= source.length(), "unfinished Unicode escape");
          String hex = source.substring(index, index + digits);
          require(hex.matches("[0-9a-fA-F]+"), "invalid Unicode escape");
          long point = Long.parseLong(hex, 16);
          require(point <= Character.MAX_CODE_POINT, "invalid Unicode code point");
          value.appendCodePoint((int) point);
          index += digits;
        }
        default -> throw new IllegalArgumentException("unsupported string escape '" + escaped + "'");
      }
    }
    throw new IllegalArgumentException("unterminated string literal");
  }
}
