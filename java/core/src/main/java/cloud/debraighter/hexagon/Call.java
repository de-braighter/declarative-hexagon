package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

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
  private Map<String, JsonNode> approved;
  private ObjectNode arguments;
  private String expectedState;

  private Call(Operation<I, O> operation, I input) {
    this.operation = operation;
    this.input = input;
  }

  public static <I, O> Call<I, O> of(Operation<I, O> operation, I input) {
    return new Call<>(operation, input);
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
   * The state an action has found. A store writes only if the item is still in this state, so that
   * of two actions at the same time one is rejected. Null if the write has no such condition.
   */
  public String expectedState() {
    return expectedState;
  }

  public Call<I, O> expectedState(String state) {
    this.expectedState = state;
    return this;
  }

  /** The private stored facts and write precondition for this update, if needed. */
  public StoredSnapshot stored() {
    return stored;
  }

  public void stored(StoredSnapshot snapshot) {
    if (stored != null) throw new IllegalStateException("Stored facts are already attached to this call");
    stored = Objects.requireNonNull(snapshot, "stored snapshot");
  }

  void approve(RuleBinding binding) {
    ObjectNode proposal = (ObjectNode) input;
    Map<String, JsonNode> facts = new LinkedHashMap<>();
    facts.put("id", proposal.path("id").deepCopy());
    binding.inputs().values().forEach(source -> {
      if (source.kind() == RuleBinding.Kind.PROPOSED) {
        facts.put(source.property(), proposal.path(source.property()).deepCopy());
      }
    });
    approved = Map.copyOf(facts);
  }

  /** Checks that the proposal still contains the facts a stored-fact rule approved. */
  public void checkApproval() {
    if (stored == null) return;
    if (approved == null) throw new IllegalStateException("Stored facts were not approved");
    ObjectNode proposal = (ObjectNode) input;
    for (var fact : approved.entrySet()) {
      if (!sameFact(fact.getValue(), proposal.path(fact.getKey()))) {
        throw Problem.conflict("An approved input changed before the write");
      }
    }
  }

  private static boolean sameFact(JsonNode approved, JsonNode actual) {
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
