package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * One of the three parts of a hexagon: driving adapter, use case or driven adapter. Every part
 * handles every call in the same way: before, apply, after. The typed methods are the port that all
 * three parts share. A part overrides the ones it offers.
 */
public abstract class Part {
  protected final Resource resource;
  private final Hook.Layer layer;

  protected Part(Resource resource, Hook.Layer layer) {
    this.resource = resource;
    this.layer = layer;
  }

  public final <I, O> void handle(Call<I, O> call) {
    prepare(call);
    resource.run(layer, Hook.Phase.BEFORE, call); // hook, does nothing by default
    call.operation().work.apply(this, call); // apply: the work of this part
    resource.run(layer, Hook.Phase.AFTER, call); // hook, does nothing by default
  }

  /** Starts a new call at this part and returns its output. */
  public final <I, O> O call(Operation<I, O> operation, I input) {
    Call<I, O> call = Call.of(operation, input);
    handle(call);
    return call.output();
  }

  /** Supplies facts needed by a part's before hook. */
  protected void prepare(Call<?, ?> call) {}

  protected void list(Call<Query, Page> call) {
    throw notOffered(call);
  }

  /** The output is the item as it was created. */
  protected void create(Call<ObjectNode, ObjectNode> call) {
    throw notOffered(call);
  }

  /** The input is the id. The output is the item, or null if there is none. */
  protected void read(Call<String, ObjectNode> call) {
    throw notOffered(call);
  }

  /** The input carries its id. The output is the item as it was updated, or null if there is none. */
  protected void update(Call<ObjectNode, ObjectNode> call) {
    throw notOffered(call);
  }

  /** The input is the id. The output is the item that was deleted, if the part knows it. */
  protected void delete(Call<String, ObjectNode> call) {
    throw notOffered(call);
  }

  /** An action of the contract. The input is the id, the output is the item after the action. */
  protected void act(Call<String, ObjectNode> call) {
    throw notOffered(call);
  }

  /** The item with this id, read for the person of the call. Ends the call if there is none. */
  protected static ObjectNode existing(Part driven, Call<?, ?> call, String id) {
    Call<String, ObjectNode> read = Call.of(Operation.READ, id).person(call.person());
    driven.handle(read);
    if (read.output() == null) throw Problem.notFound(id);
    return read.output();
  }

  /**
   * Ends the call if the caller knows only an old version of the item. This comes before the state and
   * the rules, so that the caller hears the real reason. From here on the call stands for this one version,
   * also if the caller accepts any: what is read next and what is written then belong together, and the
   * store compares once more while it writes.
   */
  protected static void latest(Part driven, Call<?, ?> call, String id) {
    if (call.expected() == null) return;
    StoredSnapshot snapshot = snapshot(driven, call, id);
    if (!call.expected().accept(snapshot.revision())) throw Problem.changed();
    call.expected(Tags.only(snapshot.revision()));
  }

  /** The item with its revision, for the person of the call. Ends the call if there is none. */
  protected static StoredSnapshot snapshot(Part driven, Call<?, ?> call, String id) {
    StoredSnapshot snapshot = ((StoredSnapshot.Reader) driven).snapshot(id);
    if (snapshot == null || !driven.resource.shows(snapshot.item(), call.person())) throw Problem.notFound(id);
    return snapshot;
  }

  private RuntimeException notOffered(Call<?, ?> call) {
    return new UnsupportedOperationException(getClass().getSimpleName() + " does not offer " + call.operation());
  }
}
