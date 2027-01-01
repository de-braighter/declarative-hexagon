package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.rules.Kernel;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Lowers typed expressions into Java expressions and ordered local definitions. */
final class RuleMethod {
  private final Kernel.Plan plan;
  private int nextLocal;

  RuleMethod(Kernel.Plan plan) {
    this.plan = plan;
  }

  String write() {
    StringBuilder code = new StringBuilder()
        .append("  private static final Map<String, Kernel.Type> INPUTS = ")
        .append(RuleSource.types(plan.inputs())).append(";\n")
        .append("  private static final Kernel.Type RETURNS = ").append(RuleSource.type(plan.returns())).append(";\n\n")
        .append("  public static Object run(Map<String, ?> facts) {\n")
        .append("    Map<String, Object> inputs = Kernel.bind(INPUTS, facts);\n");
    Map<String, String> scope = new LinkedHashMap<>();
    plan.inputs().keySet().forEach(name -> scope.put(name, "inputs.get(" + Names.string(name) + ")"));
    if (plan.guard() != null) {
      code.append("    if (!Kernel.bool(").append(expression(plan.guard(), scope)).append(")) {\n")
          .append("      throw new IllegalArgumentException(\"outside domain\");\n    }\n");
    }
    plan.derives().forEach((name, expr) -> {
      String variable = variable(name);
      code.append("    Object ").append(variable).append(" = ").append(expression(expr, scope)).append(";\n");
      scope.put(name, variable);
    });
    code.append("    Object result = ").append(expression(plan.body(), scope)).append(";\n");
    code.append(finish("result")).append("  }\n\n");
    return code.append(batches()).append(checkpointMethods())
        .append("\n  public static String advanceEncoded(String checkpoint, String page) {\n")
        .append("    return advance(checkpoint, ExactValues.decodeMap(page));\n  }\n")
        .append("\n  public static String finishEncodedCheckpoint(String checkpoint) {\n")
        .append("    return ExactValues.encode(finishCheckpoint(checkpoint));\n  }\n").toString();
  }

  private String finish(String value) {
    String result = plan.finish() == null ? value : expression(plan.finish(), Map.of("acc", value));
    return "    return Kernel.complete(RETURNS, " + result + ");\n";
  }

  private String batches() {
    StringBuilder code = new StringBuilder("  public static Object batches(Iterable<? extends Map<String, ?>> pages) {\n");
    if (!plan.streamable()) {
      return code.append("    throw new IllegalArgumentException(\"expected a streamable array fold\");\n  }\n").toString();
    }
    Kernel.Expr body = plan.body();
    String source = body.args().get(0).token();
    return code.append("    Object result = Kernel.batches(INPUTS, ").append(Names.string(source)).append(", ")
        .append(expression(body.args().get(1), Map.of()))
        .append(", pages, ").append(batchStep(source)).append(");\n")
        .append(finish("result")).append("  }\n").toString();
  }

  private String checkpointMethods() {
    StringBuilder code = new StringBuilder(
        "\n  public static String advance(String checkpoint, Map<String, ?> page) {\n");
    if (!plan.streamable()) {
      return code.append("    throw new IllegalArgumentException(\"expected a streamable array fold\");\n  }\n")
          .append("\n  public static Object finishCheckpoint(String checkpoint) {\n")
          .append("    throw new IllegalArgumentException(\"expected a streamable array fold\");\n  }\n").toString();
    }
    Kernel.Expr body = plan.body();
    String source = body.args().get(0).token();
    String identity = Names.string(plan.identity());
    return code.append("    return Kernel.advance(").append(identity).append(", INPUTS, ")
        .append(Names.string(source)).append(", ").append(expression(body.args().get(1), Map.of()))
        .append(", checkpoint, page, ").append(batchStep(source)).append(");\n  }\n")
        .append("\n  public static Object finishCheckpoint(String checkpoint) {\n")
        .append("    Object result = Kernel.checkpointValue(").append(identity).append(", checkpoint);\n")
        .append(finish("result")).append("  }\n").toString();
  }

  private String batchStep(String source) {
    Map<String, String> local = new LinkedHashMap<>();
    plan.inputs().keySet().stream().filter(name -> !name.equals(source)).forEach(name ->
        local.put(name, "context.get(" + Names.string(name) + ")"));
    local.put("acc", "acc");
    local.put("item", "item");
    return "(context, acc, item) -> " + expression(plan.body().args().get(2), local);
  }

  private String variable(String name) {
    return "v" + nextLocal++ + "_" + name.replaceAll("[^A-Za-z0-9_]", "_");
  }

  private String expression(Kernel.Expr expr, Map<String, String> scope) {
    return switch (expr.op()) {
      case "number" -> "Kernel.number(" + Names.string(expr.token()) + ")";
      case "string" -> Names.string(expr.token());
      case "boolean" -> Boolean.toString(Boolean.parseBoolean(expr.token()));
      case "empty" -> "List.of()";
      case "ref" -> reference(expr.token(), scope);
      case "record" -> expr.fields().entrySet().stream()
          .map(field -> Names.string(field.getKey()) + ", " + expression(field.getValue(), scope))
          .collect(Collectors.joining(", ", "Kernel.record(", ")"));
      // A cast makes the conditional and each lambda standalone, so javac attributes a deep rule once, not
      // speculatively at each level of overload resolution, which overflowed its stack (BOUNDS.md, finding F4).
      case "if" -> "((Object) (Kernel.bool(" + argument(expr, 0, scope) + ") ? " + argument(expr, 1, scope)
          + " : " + argument(expr, 2, scope) + "))";
      case "and" -> logical(expr, scope, " && ");
      case "or" -> logical(expr, scope, " || ");
      case "not" -> "(!Kernel.bool(" + argument(expr, 0, scope) + "))";
      case "fold" -> fold(expr, scope);
      case "template" -> template(expr, scope);
      case "field", "has", "isNull" -> "Kernel.apply(" + Names.string(expr.op()) + ", "
          + argument(expr, 0, scope) + ", " + Names.string(expr.token()) + ")";
      case "+", "-", "*", "/", "**", "<", "<=", ">", ">=", "==", "!=", "neg", "append", "round", "utf16Length",
          "daysBetween", "plusDays" ->
          expr.args().stream().map(arg -> expression(arg, scope)).collect(Collectors.joining(", ",
              "Kernel.apply(" + Names.string(expr.op()) + ", ", ")"));
      default -> throw new IllegalArgumentException("Cannot generate expression " + expr.op());
    };
  }

  private String reference(String name, Map<String, String> scope) {
    String variable = scope.get(name);
    if (variable == null) throw new IllegalArgumentException("No generated binding for " + name);
    return variable;
  }

  private String argument(Kernel.Expr expr, int position, Map<String, String> scope) {
    return expression(expr.args().get(position), scope);
  }

  private String logical(Kernel.Expr expr, Map<String, String> scope, String operator) {
    return expr.args().stream().map(arg -> "Kernel.bool(" + expression(arg, scope) + ")")
        .collect(Collectors.joining(operator, "(", ")"));
  }

  // The argument is a lambda that the body reads through one evaluation of it (BOUNDS.md, W3).
  private String template(Kernel.Expr expr, Map<String, String> scope) {
    String argument = variable("x");
    return "Kernel.template((java.util.function.Supplier<Object>) () -> " + argument(expr, 0, scope)
        + ", (java.util.function.Function<java.util.function.Supplier<Object>, Object>) " + argument + " -> "
        + argument(expr, 1, Map.of("x", argument + ".get()")) + ")";
  }

  private String fold(Kernel.Expr expr, Map<String, String> scope) {
    String accumulator = variable("acc");
    String item = variable("item");
    Map<String, String> local = new LinkedHashMap<>(scope);
    local.put("acc", accumulator);
    local.put("item", item);
    return "Kernel.fold(" + argument(expr, 0, scope) + ", " + argument(expr, 1, scope)
        + ", (java.util.function.BiFunction<Object, Object, Object>) (" + accumulator + ", " + item + ") -> "
        + argument(expr, 2, local) + ")";
  }
}
