package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The items of a resource that nobody writes: each tells of one change of an item of another resource.
 *
 * @param of the path of the resource whose changes the entries tell of
 * @param properties the property that holds what the word says, for each word that the weave file uses
 * @param values the properties of the other item that an entry shows as they were after the change, or at last before a
 *     deletion
 */
public record History(String of, Map<Word, String> properties, List<String> values) {
  /** What an entry can say of a change, each in a property of its own. */
  public enum Word {
    ITEM, AT, WHAT, BY, NAME, CHANGED;

    /** As the weave file writes it. */
    public final String word = name().toLowerCase(java.util.Locale.ROOT);
  }

  /** What a weave file says of a history. */
  record Specification(String of, String item, String at, String what, String by, String name, String changed, List<String> values) {
    History history() {
      Map<Word, String> properties = new EnumMap<>(Word.class);
      for (Word one : Word.values()) {
        String property = switch (one) {
          case ITEM -> item;
          case AT -> at;
          case WHAT -> what;
          case BY -> by;
          case NAME -> name;
          case CHANGED -> changed;
        };
        if (property != null) properties.put(one, property);
      }
      return new History(of, properties, values == null ? List.of() : values);
    }
  }

  /**
   * Finds what does not fit the contract and the rest of the weave file.
   *
   * @param entries the contracts of the resources whose items lie in tables
   */
  List<String> problems(String path, Contract.Entry entry, String driven, Declarations.Special special, Map<String, Contract.Entry> entries) {
    List<String> problems = new ArrayList<>();
    checkSurroundings(path, entry, driven, special, problems);
    properties.forEach((word, property) -> wordProblem(entry, word, property).ifPresent(problem -> problems.add("'" + property + "': " + problem)));
    Contract.Entry source = entries.get(of);
    if (source == null) problems.add(of + " is no resource of this file with the driven adapter '" + Registry.SQL + "'");
    else values.forEach(property -> valueProblem(entry, property, source).ifPresent(problem -> problems.add("'" + property + "': " + problem)));
    return problems;
  }

  /** What the contract and the rest of the weave file say that a history cannot keep. */
  private void checkSurroundings(String path, Contract.Entry entry, String driven, Declarations.Special special, List<String> problems) {
    Stream.concat(
            Stream.of(special.state() == null ? "" : "state", special.groups() == null ? "" : "groups").filter(word -> !word.isEmpty()),
            special.rowWords().entrySet().stream().filter(word -> !word.getValue().isEmpty()).map(Map.Entry::getKey))
        .forEach(word -> problems.add("'" + word + "' has no effect beside a history"));
    if (!driven.equals(Registry.SQL)) problems.add("it needs the driven adapter '" + Registry.SQL + "'");
    if (of.equals(path)) problems.add("it cannot tell of itself");
    entry.operations().stream().filter(operation -> operation != Operation.LIST && operation != Operation.READ)
        .forEach(operation -> problems.add("the contract offers '" + operation.segment() + "', but nobody writes a history"));
    if (entry.versioning().answered()) problems.add("nobody changes an entry, so it has no ETag");
    List<String> given = Stream.concat(properties.values().stream(), values.stream()).toList();
    Set<String> known = new HashSet<>();
    given.stream().filter(property -> !known.add(property)).distinct().forEach(property -> problems.add("'" + property + "' is named twice"));
    entry.properties().keySet().stream().filter(property -> !property.equals("id") && !known.contains(property))
        .forEach(property -> problems.add("nothing gives '" + property + "' a value"));
  }

  private static Optional<String> wordProblem(Contract.Entry entry, Word word, String property) {
    JsonNode schema = entry.properties().get(property);
    if (schema == null) return Optional.of("the contract has no such property");
    if (property.equals("id")) return Optional.of("'id' names the entry itself");
    String type = Resource.type(schema);
    if (word == Word.CHANGED) {
      return type.equals("array") && Resource.type(schema.path("items")).equals("string") ? Optional.empty()
          : Optional.of("it holds names, so it has to be a list of texts");
    }
    if (!type.equals("string")) return Optional.of("the property is no text");
    if (word == Word.AT && !schema.path("format").asText().equals("date-time")) {
      return Optional.of("it holds a time, so its format has to be date-time");
    }
    // Where nobody is signed in, and where nobody calls, there is no person to name.
    return (word == Word.BY || word == Word.NAME) && requires(entry, property)
        ? Optional.of("the contract requires it, but a change can happen without a person") : Optional.empty();
  }

  private Optional<String> valueProblem(Contract.Entry entry, String property, Contract.Entry source) {
    JsonNode schema = entry.properties().get(property);
    JsonNode shown = source.properties().get(property);
    if (schema == null) return Optional.of("the contract has no such property");
    if (property.equals("id")) return Optional.of("'id' names the entry itself");
    if (shown == null) return Optional.of(of + " stores no property '" + property + "'");
    if (shown.path("writeOnly").asBoolean()) return Optional.of("nobody reads '" + property + "' of " + of);
    if (!Resource.type(schema).equals(Resource.type(shown))) return Optional.of("it has another type than '" + property + "' of " + of);
    return requires(entry, property) && !requires(source, property)
        ? Optional.of("the contract requires it, but an item of " + of + " can lack '" + property + "'") : Optional.empty();
  }

  private static boolean requires(Contract.Entry entry, String property) {
    return entry.schema().path("required").valueStream().anyMatch(one -> one.asText().equals(property));
  }

  /**
   * Finds where the history would tell people what the items themselves keep from them.
   *
   * @param resource the one whose items are this history
   * @param source the one whose changes it tells of
   */
  List<String> openProblems(Resource resource, Resource source) {
    List<String> problems = new ArrayList<>();
    if (source.history() != null) problems.add(of + " is a history itself");
    if (source.own() != null && !source.own().all().everybody() && resource.own() == null) {
      problems.add("not everybody sees the items of " + of + ", so the history needs an 'own' too");
    }
    values.stream().filter(property -> source.seen().containsKey(property) && !resource.seen().containsKey(property))
        .forEach(property -> problems.add("not everybody sees '" + property + "' of " + of + ", so the history has to say under 'seen' who does"));
    return problems;
  }
}
