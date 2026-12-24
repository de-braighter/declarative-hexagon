package cloud.debraighter.hexagon.rules;

import static cloud.debraighter.hexagon.rules.RuleYaml.*;

import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** A checked graph of complete rules with explicitly declared external inputs. */
public final class RuleComposition {
  /** The most rules that one composition may reach; docs/rules.md states it, and Node refuses past it too. */
  public static final int MAX_REACHED_RULES = 1_000;

  private final String root;
  private final Map<String, Type> inputs;
  private final List<Plan> order;

  private RuleComposition(String root, Map<String, Type> inputs, List<Plan> order) {
    this.root = root;
    this.inputs = Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
    this.order = List.copyOf(order);
  }

  /** Link named inputs to external facts or declared results of same-named rules. */
  public static RuleComposition link(Map<String, Plan> library, String root, Set<String> external) {
    return new Linker(library, external).link(root);
  }

  /** Compile named compositions in the form {root: ruleName, inputs: [factName, ...]}. */
  public static Map<String, RuleComposition> compile(Path document, Map<String, Plan> library) throws IOException {
    Map<String, Object> definitions = read(document);
    require(!definitions.isEmpty(), "expected named compositions");
    Map<String, RuleComposition> compositions = new LinkedHashMap<>();
    definitions.forEach((name, value) -> {
      try {
        ExpressionParser.checkName(name);
        var definition = mapping(value, name);
        require(definition.keySet().equals(Set.of("root", "inputs")), "expected root and inputs");
        Set<String> external = new LinkedHashSet<>();
        for (Object input : sequence(definition.get("inputs"), "inputs")) {
          String fact = text(input, "input name");
          ExpressionParser.checkName(fact);
          require(external.add(fact), "duplicate input '" + fact + "'");
        }
        compositions.put(name, link(library, text(definition.get("root"), "root"), external));
      } catch (IllegalArgumentException error) {
        throw new IllegalArgumentException("Composition '" + name + "': " + error.getMessage(), error);
      }
    });
    return Collections.unmodifiableMap(compositions);
  }

  public String root() {
    return root;
  }

  public Map<String, Type> inputs() {
    return inputs;
  }

  /** Rules in dependency order. Every reachable rule appears once. */
  public List<Plan> order() {
    return order;
  }

  public Object run(Map<String, ?> facts) {
    Map<String, Object> values = Kernel.bind(inputs, facts);
    for (Plan rule : order) {
      Map<String, Object> arguments = new LinkedHashMap<>();
      rule.inputs().keySet().forEach(name -> arguments.put(name, values.get(name)));
      values.put(rule.name(), rule.run(arguments));
    }
    return values.get(root);
  }

  private static final class Linker {
    private final Map<String, Plan> library;
    private final Set<String> external;
    private final Map<String, Type> sources = new LinkedHashMap<>();
    private final Map<String, Plan> ordered = new LinkedHashMap<>();
    private final Set<String> visiting = new LinkedHashSet<>();

    Linker(Map<String, Plan> library, Set<String> external) {
      require(library != null && external != null, "expected a library and external input names");
      this.library = Map.copyOf(library);
      this.external = Set.copyOf(external);
      this.external.forEach(name -> {
        ExpressionParser.checkName(name);
        require(!this.library.containsKey(name), "ambiguous source '" + name + "'");
      });
    }

    RuleComposition link(String root) {
      require(root != null, "expected a root rule name");
      visit(root);
      require(external.equals(sources.keySet()), "unused external source");
      requireNamesApartInCase();
      return new RuleComposition(root, sources, List.copyOf(ordered.values()));
    }

    private Plan visit(String name) {
      Plan checked = ordered.get(name);
      if (checked != null) return checked;
      require(visiting.add(name), "cycle at rule '" + name + "'");
      // Counted before the walk goes deeper, so a long chain is refused before it can overflow the stack.
      require(visiting.size() + ordered.size() <= MAX_REACHED_RULES,
          "a composition reaches more than " + MAX_REACHED_RULES + " rules");
      Plan rule = library.get(name);
      require(rule != null, "unknown rule '" + name + "'");
      require(name.equals(rule.name()), "library key does not match rule name '" + name + "'");
      // A loop, not forEach with a lambda, so each level of a deep graph costs two frames of the stack, not five.
      for (var entry : rule.inputs().entrySet()) {
        String input = entry.getKey();
        Type expected = entry.getValue();
        Type supplied = external.contains(input) ? externalType(input, expected) : declaredResult(visit(input));
        require(expected.equals(supplied), "incompatible source '" + input + "' for rule '" + name + "'");
      }
      visiting.remove(name);
      ordered.put(name, rule);
      return rule;
    }

    // The generated path writes one class per rule, and CompositionSource refuses two classes whose names differ in
    // case alone, so every path refuses such rules (COMPOSITIONS.md P10).
    private void requireNamesApartInCase() {
      Map<String, String> namesByFolded = new LinkedHashMap<>();
      for (String name : ordered.keySet()) {
        String other = namesByFolded.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        require(other == null, "rule names that differ in case alone: '" + other + "' and '" + name + "'");
      }
    }

    private Type externalType(String input, Type expected) {
      Type previous = sources.putIfAbsent(input, expected);
      return previous == null ? expected : previous;
    }

    private Type declaredResult(Plan rule) {
      require(rule.returns() != null, "rule '" + rule.name() + "' needs a declared return contract");
      return rule.returns();
    }
  }
}
