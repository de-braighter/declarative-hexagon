package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.Collections;

/**
 * Everything there is to know about one resource: its contract and the differences from the weave
 * file.
 *
 * @param name the name of the item schema, for example Customer
 * @param http whether the OpenAPI contract offers the resource. Otherwise it lives on messages only
 * @param schema the item schema, with all references resolvable inside it
 * @param properties the properties of the item schema by name
 * @param parameters the query parameters of the list operation by name
 * @param countsTotal whether the contract declares the header X-Total-Count
 * @param versioning whether a change needs the latest state of an item
 * @param access who may call which operation
 * @param words what the contract says about an operation in words, if it does
 * @param documentTypes the media types beside application/json that the contract declares for reading one item, in its order
 * @param delegates the names of the three parts
 * @param columns the column of every property
 * @param references the path of the resource that a property refers to by the id of an item, by property
 * @param related every reference between this resource and others of the same file, or itself, once all are read
 * @param askable where the items are kept that rules ask about, by path: those that the rules of this resource ask, and its
 *     own if other rules ask them. Its writes wait for others if there are any
 * @param totals the properties that no item stores: what each read asks of other items, by property. They have no column
 * @param totalled where the items are kept that the totals ask about, by path, once all resources are read
 * @param numbers the properties that hold a consecutive number, which the store gives
 * @param groups what the items of this resource are groups of, or null if they are items of their own
 * @param history the changes that the items of this resource tell of, or null if they are items of their own
 * @param histories the resources that tell of the changes of this one, once all resources are read
 * @param files that the items of this resource are files, or null if they are none
 * @param filed the resources whose items are files at the items of this one, once all resources are read
 * @param own whose an item is if each person sees only the own ones, or null
 * @param seen who sees a property, for those that not everybody sees
 * @param state the property that holds the state of an item, or null
 * @param actions the transitions of the actions by name
 * @param receive the operation to call by channel
 * @param send the channel to send on by operation
 * @param hookNames the names of the hooks by their point
 * @param ruleBindings checked rule bindings by hook name
 * @param hooks the hooks themselves, once the resource is woven
 * @param queryHook the hook for special queries once the resource is woven, or null
 */
public record Resource(
    String path,
    String name,
    boolean http,
    Set<Operation<?, ?>> operations,
    ObjectNode schema,
    Map<String, ObjectNode> properties,
    Map<String, ObjectNode> parameters,
    boolean countsTotal,
    Versioning versioning,
    Map<Operation<?, ?>, Access> access,
    Map<Operation<?, ?>, String> words,
    List<String> documentTypes,
    Delegates delegates,
    String table,
    Map<String, String> columns,
    Map<String, String> references,
    List<ItemReference> related,
    Map<String, ItemTable> askable,
    Map<String, RuleQuestion> totals,
    Map<String, ItemTable> totalled,
    Map<String, ConsecutiveNumber> numbers,
    Groups groups,
    History history,
    List<Resource> histories,
    ItemFiles files,
    List<Resource> filed,
    Own own,
    Map<String, Admitted> seen,
    String state,
    Map<String, Transition> actions,
    Map<String, String> receive,
    Map<Operation<?, ?>, String> send,
    Map<String, String> hookNames,
    Map<String, RuleBinding> ruleBindings,
    Map<Hook.Point, Hook<?, ?>> hooks,
    QueryHook queryHook) {

  /**
   * The protection against changes by several callers at once, as the contract declares it.
   *
   * @param answered whether reading an item answers an ETag
   * @param expected whether every change of an item needs the header If-Match
   */
  public record Versioning(boolean answered, boolean expected) {
    public static final Versioning NONE = new Versioning(false, false);
  }

  public record Delegates(String driving, String usecase, String driven) {}

  /** Reserved physical column used by SQL adapters for conditional writes. */
  public static final String REVISION_COLUMN = "__hexagon_revision";

  /**
   * From which states an action is allowed and to which state it leads.
   *
   * @param set the input to store, by the property that receives it
   * @param input what the contract lets the caller give, or null
   * @param due when the application does the action by itself, or null
   * @param together how one call does it with several items, or null where the contract does not offer that
   */
  public record Transition(List<String> from, String to, Map<String, String> set, Input input, Due due, Together together) {
    public Transition {
      set = set == null ? Map.of() : set;
    }

    Transition with(Input input, Together together) {
      return new Transition(from, to, set, input, due, together);
    }
  }

  /**
   * The request body of an action.
   *
   * @param schema its schema, with all references resolvable inside it
   * @param properties its properties by name
   * @param required whether a call without a body breaks the contract
   */
  public record Input(ObjectNode schema, Map<String, ObjectNode> properties, boolean required) {}

  /** A resource with handwritten hooks only. */
  public Resource(String path, String name, boolean http, Set<Operation<?, ?>> operations,
      ObjectNode schema, Map<String, ObjectNode> properties, Map<String, ObjectNode> parameters,
      boolean countsTotal, Delegates delegates, String table, Map<String, String> columns,
      String state, Map<String, Transition> actions, Map<String, String> receive,
      Map<Operation<?, ?>, String> send, Map<String, String> hookNames,
      Map<Hook.Point, Hook<?, ?>> hooks, QueryHook queryHook) {
    this(path, name, http, operations, schema, properties, parameters, countsTotal, Versioning.NONE, Map.of(), Map.of(), List.of(), delegates,
        table, columns, Map.of(), List.of(), Map.of(), Map.of(), Map.of(), Map.of(), null, null, List.of(), null, List.of(), null, Map.of(), state, actions, receive, send, hookNames, Map.of(), hooks, queryHook);
  }

  /** The type of a property. A nullable type like [string, "null"] counts as string. */
  public static String type(JsonNode schema) {
    JsonNode type = schema.path("type");
    for (JsonNode candidate : type) {
      if (!candidate.asText().equals("null")) return candidate.asText();
    }
    return type.asText();
  }

  /** What each read asks for the totals of an item, by property. */
  public Map<String, Question> questions(ObjectNode item) {
    Map<String, Question> questions = new LinkedHashMap<>();
    totals.forEach((property, total) -> questions.put(property, total.with(item)));
    return questions;
  }

  /** What the totals ask, by property, as the model writes it. */
  public Map<String, String> totalDescriptions() {
    Map<String, String> descriptions = new LinkedHashMap<>();
    totals.forEach((property, total) -> descriptions.put(property, total.description()));
    return descriptions;
  }

  /** What the consecutive numbers are, by property, as the model writes it. */
  public Map<String, String> numberDescriptions() {
    Map<String, String> descriptions = new LinkedHashMap<>();
    numbers.forEach((property, number) -> descriptions.put(property, number.description()));
    return descriptions;
  }

  /**
   * The item as its message will look: with a number in each place where the store will give one. The use case checks
   * its message before the write, when nobody knows the number yet.
   */
  public ObjectNode numberedForCheck(ObjectNode item) {
    ObjectNode numbered = numbers.isEmpty() ? item : item.deepCopy();
    numbers.forEach((property, number) -> {
      if (!item.hasNonNull(property) && number.isDue(this, item)) number.show(numbered, property, number.start());
    });
    return numbered;
  }

  /** The properties that no column holds: what each read asks anew, and the content of a file, which lies beside its item. */
  static Set<String> unstored(Set<String> totals, ItemFiles files) {
    if (files == null) return totals;
    Set<String> unstored = new TreeSet<>(totals);
    unstored.add(files.property(ItemFiles.Word.CONTENT));
    return unstored;
  }

  /** The resource as its store keeps it: without the totals, and without the content of a file. */
  public Resource stored() {
    Set<String> unstored = unstored(totals.keySet(), files);
    if (unstored.isEmpty()) return this;
    ObjectNode kept = Contract.without(schema, unstored);
    Map<String, ObjectNode> known = Contract.without(properties, unstored);
    return new Resource(path, name, http, operations, kept, known, parameters, countsTotal, versioning, access, words, documentTypes, delegates,
        table, columns, references, related, askable, totals, totalled, numbers, groups, history, histories, files, filed, own, seen, state, actions, receive, send, hookNames, ruleBindings, hooks, queryHook);
  }

  /** Whether the person may know of the item. An item of somebody else counts as one that is not there. */
  public boolean shows(ObjectNode item, Person person) {
    return own == null || own.shows(item, person);
  }

  /** Gives a new item to whoever makes it, where an item belongs to somebody. */
  public void giveToMaker(ObjectNode item, Person person) {
    if (own != null) own.giveToMaker(this, item, person);
  }

  /** Ends the call if somebody who sees only the own items would give this one away. */
  public void keepWithOwner(ObjectNode item, Person person) {
    if (own != null) own.keepWithOwner(this, item, person);
  }

  /** The properties of the items that the person does not see, in the order of their names. */
  public Set<String> unseen(Person person) {
    return Seen.unseen(seen, person);
  }

  /** The item without what the person does not see. The given one stays as it is. */
  public ObjectNode shown(ObjectNode item, Person person) {
    return Seen.without(item, unseen(person));
  }

  /** Ends the call if the item that the person writes names what this person does not see. */
  public ObjectNode checkWritten(ObjectNode item, Person person) {
    return Seen.checkWritten(item, unseen(person), person);
  }

  /** Ends the call if the person would find or sort items by what this person does not see. */
  public ObjectNode checkAsked(ObjectNode parameters, Person person) {
    return Seen.checkAsked(parameters, unseen(person), person);
  }

  public boolean readOnly(String property) {
    return properties.get(property).path("readOnly").asBoolean();
  }

  public boolean usesStoredRule() {
    return ruleBindings.entrySet().stream().anyMatch(rule -> rule.getValue().usesStored()
        && rule.getKey().equals(hookNames.get("usecase.beforeUpdate")));
  }

  /** The rule before an action, or null. */
  private RuleBinding rule(Operation<?, ?> action) {
    String name = hookNames.get("usecase.before" + action);
    return name == null ? null : ruleBindings.get(name);
  }

  boolean hasRulesOnActions() {
    return operations.stream().anyMatch(operation -> operation.action && rule(operation) != null);
  }

  /**
   * Ends the call if a rule does not allow the action. The use case for actions asks this once it knows that
   * the state allows the action, and writes only if the item is still the one that the rule has seen.
   */
  public void judge(Operation<?, ?> action, ObjectNode stored, ObjectNode input) {
    judge(action, stored, input, null);
  }

  /**
   * The same for a use case that lets the rule ask other items.
   *
   * @return what the rule was told, which belongs to the call that writes
   */
  public List<Question.Answered> judge(Operation<?, ?> action, ObjectNode stored, ObjectNode input, Question.Answers answers) {
    RuleBinding rule = rule(action);
    return rule == null ? List.of() : rule.judge(stored, input, answers);
  }

  /** Whether a rule of this resource asks other items. */
  public boolean asksOthers() {
    return ruleBindings.values().stream().anyMatch(binding -> !binding.asks().isEmpty());
  }

  /** What the contract does not restrict is open. */
  public Access access(Operation<?, ?> operation) {
    return access.getOrDefault(operation, Access.EVERYBODY);
  }

  /** Whether its store writes entries beside the items, or its entries are written beside the items of another one. */
  public boolean hasHistory() {
    return history != null || !histories.isEmpty();
  }

  /** The actions that one call does with several items, in the order of their names. */
  public List<Together> togethers() {
    return actions.values().stream().map(Transition::together).filter(java.util.Objects::nonNull)
        .sorted(java.util.Comparator.comparing(together -> together.operation().name)).toList();
  }

  /** The calls that are not for everybody: operations, then actions with several items. */
  List<Operation<?, ?>> closed() {
    List<Operation<?, ?>> closed = new java.util.ArrayList<>(operations().stream().filter(operation -> !access(operation).open()).toList());
    togethers().stream().filter(together -> !together.access().open()).forEach(together -> closed.add(together.operation()));
    return closed;
  }

  /** Whether a call is not for everybody, so somebody has to know the persons. */
  boolean asksForPerson() {
    return !closed().isEmpty();
  }

  /** Whether the store has to keep a revision of every item, for its rules or for the ETag. */
  public boolean tracksRevision() {
    return requiresRevision() || versioning.answered();
  }

  /** Every write to this resource participates in the same row revision protocol. */
  public boolean requiresRevision() {
    return usesStoredRule() || ruleBindings.values().stream().anyMatch(RuleBinding::hasOutputs);
  }

  /** The fields owned by rule output bindings, including fields assigned only on one write. */
  public Set<String> managedOutputs() {
    Set<String> fields = new TreeSet<>();
    ruleBindings.values().forEach(binding -> fields.addAll(binding.outputs().keySet()));
    return Collections.unmodifiableSet(fields);
  }

  /** The same resource for the carrier of the messages, with the addresses that are used on the way. */
  Resource on(Map<String, String> addresses) {
    if (addresses.isEmpty()) return this;
    Map<String, String> receives = new java.util.LinkedHashMap<>();
    receive.forEach((address, does) -> receives.put(addresses.getOrDefault(address, address), does));
    Map<Operation<?, ?>, String> sends = new java.util.HashMap<>();
    send.forEach((operation, address) -> sends.put(operation, addresses.getOrDefault(address, address)));
    return new Resource(path, name, http, operations, schema, properties, parameters, countsTotal, versioning, access, words, documentTypes, delegates,
        table, columns, references, related, askable, totals, totalled, numbers, groups, history, histories, files, filed, own, seen, state, actions, receives, sends, hookNames, ruleBindings, hooks, queryHook);
  }

  Resource relatedBy(List<ItemReference> related, Map<String, ItemTable> askable, Map<String, ItemTable> totalled,
      List<Resource> histories, List<Resource> filed) {
    return new Resource(path, name, http, operations, schema, properties, parameters, countsTotal, versioning, access, words, documentTypes, delegates,
        table, columns, references, related, askable, totals, totalled, numbers, groups, history, histories, files, filed, own, seen, state, actions, receive, send, hookNames, ruleBindings, hooks, queryHook);
  }

  Resource woven(Map<Hook.Point, Hook<?, ?>> hooks, QueryHook queryHook) {
    return new Resource(path, name, http, operations, schema, properties, parameters, countsTotal, versioning, access, words, documentTypes, delegates,
        table, columns, references, related, askable, totals, totalled, numbers, groups, history, histories, files, filed, own, seen, state, actions, receive, send, hookNames, ruleBindings, hooks, queryHook);
  }

  /** The weaver has checked that the types of the hook fit the operation. */
  @SuppressWarnings("unchecked")
  <I, O> void run(Hook.Layer layer, Hook.Phase phase, Call<I, O> call) {
    Hook<I, O> hook = (Hook<I, O>) hooks.get(new Hook.Point(layer, phase, call.operation()));
    if (hook != null) hook.apply(call);
  }
}
