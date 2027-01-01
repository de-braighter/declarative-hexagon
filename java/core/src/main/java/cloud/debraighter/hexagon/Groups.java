package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import cloud.debraighter.hexagon.rules.Kernel.Kind;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The items of a resource that nobody writes: each is a group of the items of another one, made at each read.
 *
 * @param of the path of the resource whose items are put into groups
 * @param by what the items of a group have in common, by the property that shows it
 * @param totals what they add up to, by property. At least one, and all of them ask with the same conditions
 */
public record Groups(String of, Map<String, Key> by, Map<String, RuleQuestion> totals) {
  /** The part of a date that puts items into one group. */
  public enum Period {
    YEAR, QUARTER, MONTH;

    /** As the weave file writes it. */
    final String word = name().toLowerCase(java.util.Locale.ROOT);
  }

  /** @param period the part of the date that counts, or null for the value as it is */
  public record Key(String property, Period period) {
    static Key of(JsonNode specification) {
      for (Period one : Period.values()) {
        if (specification.has(one.word)) return new Key(specification.path(one.word).asText(), one);
      }
      return new Key(specification.asText(), null);
    }

    /** As the model writes it: {@code issued}, or {@code month of issued}. */
    String description() {
      return period == null ? property : period.word + " of " + property;
    }
  }

  /** What a weave file says of the groups. */
  record Specification(String of, JsonNode where, Map<String, JsonNode> by, Map<String, JsonNode> totals) {}

  /** The kinds of values that a group can have in common. A decimal is none, since 1.5 and 1.50 are written apart. */
  private static final Set<String> KEY_TYPES = Set.of("string", "integer", "boolean");

  /** What each group asks of its items, by property. */
  public Map<String, Question> questions() {
    Map<String, Question> questions = new LinkedHashMap<>();
    totals.forEach((property, total) -> questions.put(property, total.with(JsonNodeFactory.instance.objectNode())));
    return questions;
  }

  /** What the groups have in common, by property, as the model writes it. */
  public Map<String, String> keyDescriptions() {
    Map<String, String> descriptions = new LinkedHashMap<>();
    by.forEach((property, key) -> descriptions.put(property, key.description()));
    return descriptions;
  }

  /** What the totals ask, by property, as the model writes it. */
  public Map<String, String> totalDescriptions() {
    Map<String, String> descriptions = new LinkedHashMap<>();
    totals.forEach((property, total) -> descriptions.put(property, total.description()));
    return descriptions;
  }

  /** Reads a total of the items of a group. */
  interface Totals {
    RuleQuestion total(JsonNode specification, Kind kind);
  }

  /**
   * The groups of a resource, or null if it has none or they do not fit.
   *
   * @param entries the contracts of the resources whose items lie in tables
   */
  static Groups read(Contract.Entry entry, String driven, Declarations.Special special, Map<String, Contract.Entry> entries,
      Totals rules, List<String> problems) {
    Specification groups = special.groups();
    if (groups == null) return null;
    int before = problems.size();
    checkSurroundings(entry, driven, special, problems);
    Map<String, Key> by = new LinkedHashMap<>();
    groups.by().forEach((name, key) -> by.put(name, Key.of(key)));
    Contract.Entry source = entries.get(groups.of());
    if (source == null) {
      problems.add(groups.of() + " is no resource of this file with the driven adapter '" + Registry.SQL + "'");
      return null;
    }
    by.forEach((name, key) -> keyProblem(entry, name, key, source, groups.of()).ifPresent(problem -> problems.add("'" + name + "': " + problem)));
    Map<String, RuleQuestion> totals = new LinkedHashMap<>();
    groups.totals().forEach((name, specification) -> {
      try {
        totals.put(name, total(entry, groups, source, name, specification, rules));
      } catch (IllegalArgumentException error) {
        problems.add("'" + name + "': " + error.getMessage());
      }
    });
    return problems.size() == before ? new Groups(groups.of(), by, totals) : null;
  }

  /** What the contract and the rest of the weave file say that a group cannot keep. */
  private static void checkSurroundings(Contract.Entry entry, String driven, Declarations.Special special, List<String> problems) {
    wordsBeside(special).forEach(word -> problems.add("'" + word + "' has no effect beside groups"));
    if (!driven.equals(Registry.SQL)) problems.add("it needs the driven adapter '" + Registry.SQL + "'");
    entry.operations().stream().filter(operation -> operation != Operation.LIST && operation != Operation.READ)
        .forEach(operation -> problems.add("the contract offers '" + operation.segment() + "', but nobody writes a group"));
    if (entry.versioning().answered()) problems.add("nobody writes a group, so it has no ETag");
    Set<String> given = new TreeSet<>(special.groups().by().keySet());
    given.addAll(special.groups().totals().keySet());
    given.add("id");
    entry.properties().keySet().stream().filter(property -> !given.contains(property))
        .forEach(property -> problems.add("'" + property + "' gets its value neither by 'by' nor by 'totals'"));
  }

  private static List<String> wordsBeside(Declarations.Special special) {
    List<String> words = new ArrayList<>();
    if (special.table() != null) words.add("table");
    if (special.state() != null) words.add("state");
    Map<String, Map<String, ?>> beside = new LinkedHashMap<>();
    beside.put("columns", special.columns());
    beside.put("references", special.references());
    beside.put("totals", special.totals());
    beside.put("numbers", special.numbers());
    beside.put("actions", special.actions());
    beside.put("receive", special.receive());
    beside.put("send", special.send());
    beside.put("ruleBindings", special.ruleBindings());
    beside.forEach((word, entries) -> {
      if (!entries.isEmpty()) words.add(word);
    });
    return words;
  }

  private static Optional<String> keyProblem(Contract.Entry entry, String name, Key key, Contract.Entry source, String of) {
    JsonNode schema = entry.properties().get(name);
    JsonNode asked = source.properties().get(key.property());
    String asks = "'" + key.property() + "' of " + of;
    if (schema == null) return Optional.of("the contract has no such property");
    if (name.equals("id")) return Optional.of("'id' names the group itself");
    if (asked == null) return Optional.of(of + " has no property '" + key.property() + "'");
    if (asked.path("writeOnly").asBoolean()) return Optional.of("nobody reads " + asks);
    String type = Resource.type(asked);
    if (key.period() != null && !(type.equals("string") && asked.path("format").asText().equals("date"))) {
      return Optional.of(asks + " is no date");
    }
    if (!KEY_TYPES.contains(type)) return Optional.of(asks + " is no text, whole number or truth value");
    if (!Resource.type(schema).equals(type)) return Optional.of("it has another type than " + asks);
    return requires(entry, name) && !requires(source, key.property())
        ? Optional.of("the contract requires it, but an item of " + of + " can lack '" + key.property() + "'") : Optional.empty();
  }

  private static boolean requires(Contract.Entry entry, String property) {
    return entry.schema().path("required").valueStream().anyMatch(one -> one.asText().equals(property));
  }

  private static RuleQuestion total(Contract.Entry entry, Specification groups, Contract.Entry source, String name, JsonNode specification,
      Totals rules) {
    JsonNode schema = entry.properties().get(name);
    require(schema != null, "the contract has no such property");
    require(!groups.by().containsKey(name), "it stands under 'by' too");
    String type = Resource.type(schema);
    require(type.equals("integer") || type.equals("number"), "the property is no number");
    JsonNode summed = specification.get("sum");
    JsonNode asked = summed == null ? null : source.properties().get(summed.asText());
    require(asked == null || !asked.path("writeOnly").asBoolean(), "nobody reads '" + (summed == null ? "" : summed.asText()) + "' of " + groups.of());
    sources(groups.where()).stream().filter(one -> !one.startsWith("context.")).findFirst().ifPresent(one -> {
      throw new IllegalArgumentException("source '" + one + "': a group compares with the context only");
    });
    var question = JsonNodeFactory.instance.objectNode();
    if (summed == null) question.put("count", groups.of());
    else question.put("of", groups.of()).set("sum", summed);
    if (groups.where() != null) question.set("where", groups.where());
    return rules.total(question, type.equals("integer") ? Kind.INTEGER : Kind.NUMBER);
  }

  /** What the conditions compare with, in the order of the letters. */
  private static List<String> sources(JsonNode where) {
    if (where == null) return List.of();
    return where.valueStream().flatMap(wanted -> wanted.isTextual() ? java.util.stream.Stream.of(wanted) : wanted.valueStream())
        .map(JsonNode::asText).sorted().toList();
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }
}
