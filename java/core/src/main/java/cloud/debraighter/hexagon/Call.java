package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * One call of one operation on its way through the hexagon and back. Every part and every hook
 * works on this same structure: the input is read from it, the output is written to it.
 *
 * @param <I> the input, as the operation declares it
 * @param <O> the output, as the operation declares it
 */
public final class Call<I, O> {
  private final Operation<I, O> operation;
  private I input;
  private O output;
  private StoredSnapshot stored;
  private ObjectNode arguments;
  private ObjectNode unchanged;
  private Tags expected;
  private Person person;
  private String revision;
  private Set<String> unseen = Set.of();
  private final Map<String, JsonNode> approved = new LinkedHashMap<>();
  private ObjectNode managedResult;
  private Question.Answers answers;
  private List<Question.Answered> asked = List.of();
  private String action;
  private Consumer<ObjectNode> beforeWrite;

  private Call(Operation<I, O> operation, I input) {
    this.operation = operation;
    this.input = input;
  }

  public static <I, O> Call<I, O> of(Operation<I, O> operation, I input) {
    return new Call<>(operation, input);
  }

  /**
   * Adds a check of the item that this call is about to write, or, for a delete, of the item it removes. A step after
   * the write, such as sending a message, checks there what it would refuse later, so that a refusal stores nothing.
   */
  public Call<I, O> addCheckBeforeWrite(Consumer<ObjectNode> check) {
    Consumer<ObjectNode> earlier = beforeWrite;
    beforeWrite = earlier == null ? check : earlier.andThen(check);
    return this;
  }

  /** Runs the checks of {@link #addCheckBeforeWrite}. A use case calls it with the item right before the store writes it;
   * a use case written by hand that leaves it out stores first and is refused by the send after. */
  public void checkBeforeWrite(ObjectNode item) {
    if (beforeWrite != null) beforeWrite.accept(item);
  }

  public Operation<I, O> operation() {
    return operation;
  }

  public I input() {
    return input;
  }

  public Call<I, O> input(I input) {
    this.input = input;
    return this;
  }

  /** What the caller gives to an action besides the id, such as a reason. Null if there is nothing. */
  public ObjectNode arguments() {
    return arguments;
  }

  public Call<I, O> arguments(ObjectNode arguments) {
    this.arguments = arguments;
    return this;
  }

  /**
   * What a use case has read and builds on, by property. A store writes only if all of it is still
   * stored, so that nobody undoes what somebody else has done meanwhile. Null if the write has no such condition.
   */
  public ObjectNode unchanged() {
    return unchanged;
  }

  /** @param properties as they were read. One without a value has to be null */
  public Call<I, O> unchanged(ObjectNode properties) {
    this.unchanged = properties;
    return this;
  }

  /** Who acts. Null if nobody is signed in, and always null for a message. */
  public Person person() {
    return person;
  }

  public Call<I, O> person(Person person) {
    this.person = person;
    return this;
  }

  /** The properties that whoever calls does not see. An update keeps them, and a search does not look at them. */
  public Set<String> unseen() {
    return unseen;
  }

  public Call<I, O> unseen(Set<String> properties) {
    this.unseen = Set.copyOf(properties);
    return this;
  }

  /** The versions of the item that the caller accepts, or null. A store writes only if it still holds one of them. */
  public Tags expected() {
    return expected;
  }

  public Call<I, O> expected(Tags tags) {
    this.expected = tags;
    return this;
  }

  /** The revision of the item that was read, if the store keeps one. */
  public String revision() {
    return revision;
  }

  public void revision(String revision) {
    this.revision = revision;
  }

  /** The private stored facts and write precondition for this update, if needed. */
  public StoredSnapshot stored() {
    return stored;
  }

  public void stored(StoredSnapshot snapshot) {
    if (stored != null) throw new IllegalStateException("Stored facts are already attached to this call");
    stored = Objects.requireNonNull(snapshot, "stored snapshot");
  }

  /** Who answers the questions of a rule about other items, or null. */
  Question.Answers answers() {
    return answers;
  }

  public void answers(Question.Answers answers) {
    this.answers = answers;
  }

  /** What rules were told of other items. A store writes only if it would tell them the same again. */
  public List<Question.Answered> asked() {
    return asked;
  }

  public Call<I, O> asked(List<Question.Answered> asked) {
    this.asked = List.copyOf(asked);
    return this;
  }

  /** The name of the action that makes this update, or null. A history tells it. */
  public String action() {
    return action;
  }

  public Call<I, O> action(String name) {
    this.action = name;
    return this;
  }

  void approve(RuleBinding binding, ObjectNode result) {
    ObjectNode proposal = (ObjectNode) input;
    rememberIdentity();
    binding.proposedProperties().forEach(property ->
        approved.putIfAbsent(property, proposal.path(property).deepCopy()));
    managedResult = Objects.requireNonNull(result, "rule result").deepCopy();
  }

  /** Keeps the identity assigned by the use case before a write hook runs. */
  public void rememberIdentity() {
    ObjectNode proposal = stored == null ? (ObjectNode) input : stored.item();
    approved.putIfAbsent("id", proposal.path("id").deepCopy());
  }

  /** Restores stored or computed values after the use case has prepared the item. */
  public void prepareManagedOutputs(Set<String> managed) {
    if (managed.isEmpty()) return;
    if (operation == Operation.UPDATE && stored == null) {
      throw new IllegalStateException("Managed values require a stored snapshot for updates");
    }
    ObjectNode proposal = (ObjectNode) input;
    ObjectNode previous = stored == null ? null : stored.item();
    rememberIdentity();
    proposal.set("id", approved.get("id").deepCopy());
    for (String name : managed) {
      JsonNode value = managedResult != null && managedResult.has(name) ? managedResult.get(name)
          : previous == null ? null : previous.get(name);
      if (value == null || value.isNull()) proposal.remove(name);
      else proposal.set(name, value.deepCopy());
      approved.putIfAbsent(name, proposal.path(name).deepCopy());
    }
  }

  /** Checks that all approved inputs and managed outputs still describe the write. */
  public void checkApproval() {
    checkApproval(Set.of());
  }

  public void checkApproval(Set<String> managed) {
    if (stored != null && approved.isEmpty()) throw new IllegalStateException("Stored facts were not approved");
    if (!managed.isEmpty() && (!approved.containsKey("id") || !approved.keySet().containsAll(managed)
        || operation == Operation.UPDATE && stored == null)) {
      throw new IllegalStateException("Managed values were not prepared for this write");
    }
    if (approved.isEmpty()) return;
    if (!(input instanceof ObjectNode proposal)) throw Problem.conflict("The approved write was changed");
    for (var fact : approved.entrySet()) {
      if (!sameFact(fact.getValue(), proposal.path(fact.getKey()))) {
        throw Problem.conflict("An approved value changed before the write");
      }
    }
  }

  private static boolean sameFact(JsonNode approved, JsonNode actual) {
    if ((approved.isMissingNode() || approved.isNull()) && (actual.isMissingNode() || actual.isNull())) return true;
    if (approved.isNumber() && actual.isNumber()) {
      return approved.decimalValue().compareTo(actual.decimalValue()) == 0;
    }
    return approved.equals(actual);
  }

  /** Null on the way in, and on the way back if there is nothing to return. */
  public O output() {
    return output;
  }

  public Call<I, O> output(O output) {
    this.output = output;
    return this;
  }
}
