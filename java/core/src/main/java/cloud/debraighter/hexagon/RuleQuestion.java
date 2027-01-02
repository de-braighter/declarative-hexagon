package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.Question.Comparison;
import cloud.debraighter.hexagon.Question.Measure;
import cloud.debraighter.hexagon.rules.Kernel.Kind;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * What an input of a rule asks of other items, before the values of a call are known.
 *
 * @param own whether it asks the resource of the rule itself, where the item of the call never counts
 * @param description as the model and the archive write it
 */
record RuleQuestion(String of, Measure measure, String property, String reference, List<Condition> conditions, boolean own,
    String description) {
  /** A condition whose value a source of the rule gives. */
  record Condition(String property, Comparison comparison, RuleBinding.Source source) {}

  /**
   * What a rule may ask beside its own item.
   *
   * @param path the resource of the rule
   * @param references the paths that its properties refer to
   * @param entries the contracts of the resources whose items lie in tables
   */
  record Others(String path, Map<String, String> references, Map<String, Contract.Entry> entries) {
    private Contract.Entry entry(String of) {
      Contract.Entry entry = entries.get(of);
      require(entry != null, of + " is no resource of this file with the driven adapter '" + Registry.SQL + "'");
      return entry;
    }
  }

  /** Reads a source of the item, an input or the context, and checks it against the type that its place takes. */
  interface Sources {
    RuleBinding.Source source(String source, Type expected);
  }

  private static final Pattern REFERENCED = Pattern.compile("referenced\\.([^.]+)\\.([^.]+)");

  /** The question of a source, or null if the source asks nothing. */
  static RuleQuestion of(Others others, JsonNode specification, Type expected, String holder, Sources sources) {
    if (specification.isTextual()) return referenced(others, specification.asText(), expected, holder, sources, false);
    boolean counts = specification.has("count");
    return counts || specification.has("sum") ? total(others, specification, counts, expected, sources) : null;
  }

  /**
   * {@code referenced.material.price} is the price of the item that the property material names.
   *
   * @param optional whether something else stands in for a value that is missing
   */
  static RuleQuestion referenced(Others others, String text, Type expected, String holder, Sources sources, boolean optional) {
    Matcher parts = REFERENCED.matcher(text);
    if (!parts.matches()) return null;
    String reference = parts.group(1);
    String property = parts.group(2);
    String of = others.references().get(reference);
    require(of != null, "source '" + text + "': '" + reference + "' is no reference of this resource");
    Contract.Entry entry = others.entry(of);
    JsonNode schema = entry.properties().get(property);
    require(schema != null && !schema.path("writeOnly").asBoolean() && (optional || !schema.path("nullable").asBoolean()
            && entry.schema().path("required").valueStream().anyMatch(name -> name.asText().equals(property))),
        "expected a " + (optional ? "" : "required ") + "readable property of " + of + ", got '" + text + "'");
    requireFit(text, schema, expected, entry.schema(), optional);
    Condition named = new Condition("id", Comparison.IS, sources.source(holder + "." + reference, Type.scalar(Kind.STRING)));
    return new RuleQuestion(of, Measure.VALUE, property, reference, List.of(named), false, text);
  }

  private static RuleQuestion total(Others others, JsonNode specification, boolean counts, Type expected, Sources sources) {
    String of = specification.path(counts ? "count" : "of").asText();
    String property = counts ? null : specification.path("sum").asText();
    Contract.Entry entry = others.entry(of);
    List<Condition> conditions = conditions(entry, of, specification.path("where"), sources);
    String measured = counts ? "count " + of : "sum " + property + " of " + of;
    ObjectNode schema = JsonNodeFactory.instance.objectNode().put("type", counts ? "integer" : summed(entry, of, property));
    requireFit(measured, schema, expected, JsonNodeFactory.instance.objectNode(), false);
    return new RuleQuestion(of, counts ? Measure.COUNT : Measure.SUM, property, null, conditions, of.equals(others.path()),
        conditions.isEmpty() ? measured : measured + " where " + conditions.stream().map(RuleQuestion::words).collect(Collectors.joining(", ")));
  }

  private static String words(Condition condition) {
    return condition.property() + " " + condition.comparison().word + " " + condition.source().description();
  }

  private static String summed(Contract.Entry entry, String of, String property) {
    String type = type(entry, property);
    require(type.equals("integer") || type.equals("number"), "cannot sum '" + property + "' of " + of + ", which is no number");
    return type;
  }

  /** The conditions in the order of their properties and comparisons, as every build writes and asks them. */
  private static List<Condition> conditions(Contract.Entry entry, String of, JsonNode where, Sources sources) {
    List<Condition> conditions = new ArrayList<>();
    sorted(where).forEach((property, wanted) -> {
      String type = type(entry, property);
      require(Set.of("string", "integer", "number", "boolean").contains(type),
          "where: '" + property + "' is no text, number or truth value of " + of);
      Kind kind = Kind.valueOf(type.toUpperCase(java.util.Locale.ROOT));
      Map<String, JsonNode> compared = wanted.isTextual() ? Map.of(Comparison.IS.word, wanted) : sorted(wanted);
      compared.forEach((word, source) -> {
        Comparison comparison = Comparison.of(word);
        require(kind != Kind.BOOLEAN || comparison == Comparison.IS, "where: '" + property + "' is a truth value, which has no order");
        conditions.add(new Condition(property, comparison, sources.source(source.asText(), Type.scalar(kind))));
      });
    });
    return List.copyOf(conditions);
  }

  private static String type(Contract.Entry entry, String property) {
    ObjectNode schema = entry.properties().get(property);
    return schema == null ? "" : Resource.type(schema);
  }

  private static Map<String, JsonNode> sorted(JsonNode object) {
    Map<String, JsonNode> members = new TreeMap<>();
    object.properties().forEach(member -> members.put(member.getKey(), member.getValue()));
    return members;
  }

  Map<String, RuleBinding.Source> arguments() {
    Map<String, RuleBinding.Source> arguments = new LinkedHashMap<>();
    conditions.forEach(one -> arguments.put(one.property() + " " + one.comparison().word, one.source()));
    return arguments;
  }

  /** The question with the values of one call. */
  Question with(RuleBinding.Facts facts) {
    JsonNode id = facts.proposal() != null && facts.proposal().hasNonNull("id") ? facts.proposal().get("id")
        : facts.stored() == null ? null : facts.stored().get("id");
    return new Question(of, measure, property, reference,
        conditions.stream().map(one -> new Question.Condition(one.property(), one.comparison(), one.source().node(facts))).toList(),
        own && id != null && id.isTextual() ? id.asText() : null);
  }

  /** The question of a total, with the values of the item that shows it. What is empty there fits no item. */
  Question with(ObjectNode stored) {
    RuleBinding.Facts facts = new RuleBinding.Facts(null, stored, null);
    return new Question(of, measure, property, reference, conditions.stream().map(one -> new Question.Condition(one.property(), one.comparison(),
        empty(one.source(), stored) ? stored.nullNode() : one.source().node(facts))).toList(), own ? stored.path("id").asText() : null);
  }

  private static boolean empty(RuleBinding.Source source, ObjectNode stored) {
    return source.kind() == RuleBinding.Kind.STORED && !stored.hasNonNull(source.property());
  }

  private static void requireFit(String source, JsonNode schema, Type expected, JsonNode root, boolean optional) {
    String unfit = RuleFit.problem(schema, expected, root, optional);
    require(unfit == null, "source '" + source + "' " + unfit);
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }
}
