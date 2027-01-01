package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Whose an item is. Each person sees and changes only the own ones, and an item of somebody else is not there.
 *
 * @param by the property that holds the id of the person. If it is read-only, an item belongs to whoever has made it
 * @param name the property that holds the name of the person, for others to read, or null
 * @param all the roles of which one is enough to see and change the items of everybody
 */
public record Own(String by, String name, List<String> all) {
  public Own {
    all = all == null ? List.of() : List.copyOf(all);
  }

  /**
   * Refuses owners that do not fit the contract.
   *
   * @param entry the contract with the totals
   * @param stored the contract without them
   */
  void check(boolean http, Contract.Entry entry, Contract.Entry stored, Resource.Delegates delegates, Declarations.Special special,
      Map<String, RuleBinding> rules) {
    require(delegates.driven().equals(Registry.SQL) && delegates.usecase().equals(Registry.CRUD),
        "it needs the use case '" + Registry.CRUD + "' and the driven adapter '" + Registry.SQL + "'");
    // Who is not signed in would otherwise see the items of everybody.
    require(http, "only messages reach the items, and they belong to nobody");
    List<String> open = Stream.concat(
            entry.operations().stream().filter(operation -> entry.access().getOrDefault(operation, Access.EVERYBODY).open()),
            entry.togethers().values().stream().filter(together -> together.access().open()).map(Together::operation))
        .map(Object::toString).distinct().sorted().toList();
    require(open.isEmpty(), "everybody may call " + open + ", also without a sign-in");
    checkProperty(by, stored, special, rules);
    if (name == null) return;
    require(!name.equals(by), "'" + name + "' cannot hold both the id and the name");
    checkProperty(name, stored, special, rules);
    // A caller who names somebody else names an id, and nobody knows the name of it.
    for (String property : List.of(by, name)) {
      require(stored.properties().get(property).path("readOnly").asBoolean(), "with a name, '" + property + "' has to be read-only");
    }
  }

  private static void checkProperty(String property, Contract.Entry stored, Declarations.Special special, Map<String, RuleBinding> rules) {
    require(!property.equals("id"), "'id' names the item itself");
    ObjectNode schema = stored.properties().get(property);
    require(schema != null && Resource.type(schema).equals("string"), "'" + property + "' is no text of the item");
    require(!property.equals(special.state()), "'" + property + "' is the state of the item");
    require(!special.numbers().containsKey(property), "'" + property + "' is a consecutive number");
    rules.values().forEach(rule -> require(!rule.outputs().containsKey(property),
        "'" + property + "' already gets its value from the rule '" + rule.name() + "'"));
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  /** As the model writes it, such as {@code by workerId named worker, all for [LEAD]}. */
  public String description() {
    return "by " + by + (name == null ? "" : " named " + name) + (all.isEmpty() ? "" : ", all for " + all);
  }

  /** Whether the person sees only the own items. Where nobody acts, such as for a message, all of them count. */
  public boolean limits(Person person) {
    return person != null && all.stream().noneMatch(person::has);
  }

  /** An item of somebody else is not there for the person. */
  boolean shows(ObjectNode item, Person person) {
    return !limits(person) || item.path(by).isTextual() && item.path(by).textValue().equals(person.id());
  }

  /** A new item belongs to whoever makes it, unless somebody who may says otherwise. */
  void giveToMaker(Resource resource, ObjectNode item, Person person) {
    if (person == null) return;
    if (!resource.readOnly(by)) {
      keepWithOwner(resource, item, person);
      return;
    }
    item.put(by, person.id());
    if (name != null) item.put(name, person.name());
  }

  /** Whoever sees only the own items cannot give one away. */
  void keepWithOwner(Resource resource, ObjectNode item, Person person) {
    if (!limits(person) || resource.readOnly(by)) return;
    JsonNode named = item.path(by);
    if (named.isMissingNode() || named.isNull()) item.put(by, person.id());
    else if (!named.asText().equals(person.id())) throw Problem.notYours(by);
  }
}
