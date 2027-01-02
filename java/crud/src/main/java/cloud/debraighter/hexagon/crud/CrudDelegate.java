package cloud.debraighter.hexagon.crud;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Own;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Question;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.StoredSnapshot;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.UUID;

/** The CRUD use cases for every resource. Business rules enter through hooks. */
public class CrudDelegate extends Part {
  private final Part driven;

  public CrudDelegate(Resource resource, Part driven) {
    super(resource, Hook.Layer.USECASE);
    this.driven = driven;
    if (resource.requiresRevision() && !(driven instanceof StoredSnapshot.Reader)) {
      throw new IllegalArgumentException(resource.path() + ": stored rules and managed values need a store that supports conditional updates");
    }
    if (resource.asksOthers() && !(driven instanceof Question.Answers)) {
      throw new IllegalArgumentException(resource.path() + ": rules that ask other items need a store that answers them");
    }
  }

  public static Aspect aspect() {
    return registry -> registry.useCase(Registry.CRUD, CrudDelegate::new);
  }

  @Override
  protected void prepare(Call<?, ?> call) {
    if (call.operation() == Operation.UPDATE) latest(driven, call, ((ObjectNode) call.input()).path("id").asText());
    if (call.operation() == Operation.DELETE) latest(driven, call, (String) call.input());
    if (call.operation() == Operation.UPDATE && resource.requiresRevision()) {
      String id = ((ObjectNode) call.input()).path("id").asText();
      call.stored(snapshot(driven, call, id));
    }
    if (call.operation() == Operation.UPDATE) {
      resource.keepWithOwner((ObjectNode) call.input(), call.person());
      keepUnseen((ObjectNode) call.input(), call);
    }
    if (call.operation() == Operation.CREATE) resource.giveToMaker((ObjectNode) call.input(), call.person());
    boolean asks = resource.asksOthers();
    if (asks) call.answers((Question.Answers) driven);
    // A rule that gives a value or asks others approves one item, so a new one gets its id before any rule or hook sees it.
    if (call.operation() == Operation.CREATE && (asks || !resource.managedOutputs().isEmpty())) {
      assignId((ObjectNode) call.input());
      call.rememberIdentity();
    }
  }

  /** What the caller does not see stays as it is, and a rule about the item sees it before the write. */
  private void keepUnseen(ObjectNode item, Call<?, ?> call) {
    if (call.unseen().isEmpty()) return;
    ObjectNode stored = call.stored() == null ? existing(driven, call, item.path("id").asText()) : call.stored().item();
    call.unseen().stream().filter(stored::has).forEach(name -> item.set(name, stored.get(name)));
  }

  @Override
  protected void list(Call<Query, Page> call) {
    driven.handle(call);
  }

  @Override
  protected void create(Call<ObjectNode, ObjectNode> call) {
    // A driving adapter may bring the id along, as a message does. Otherwise the item gets a new one.
    assignId(call.input());
    if (resource.state() != null) {
      // A new item starts in the state the contract declares as default.
      call.input().set(resource.state(), resource.properties().get(resource.state()).path("default"));
    }
    call.prepareManagedOutputs(resource.managedOutputs());
    call.checkBeforeWrite(resource.numberedForCheck(call.input()));
    driven.handle(call);
  }

  private static void assignId(ObjectNode item) {
    if (!item.hasNonNull("id")) item.put("id", UUID.randomUUID().toString());
  }

  @Override
  protected void read(Call<String, ObjectNode> call) {
    driven.handle(call);
    if (call.output() == null) throw Problem.notFound(call.input());
  }

  @Override
  protected void update(Call<ObjectNode, ObjectNode> call) {
    String id = call.input().path("id").asText();
    ObjectNode existing = call.stored() == null ? existing(driven, call, id) : call.stored().item();
    // What is read-only, such as the state, is not replaced by an update: it keeps its value.
    // Because the old value is written back, what an action has done in between would get lost.
    // So it is with the owner, where only the owner may write, and with what the caller does not see.
    Own owner = resource.own() != null && resource.own().limits(call.person()) ? resource.own() : null;
    ObjectNode kept = existing.objectNode();
    resource.properties().forEach((name, schema) -> {
      if (!schema.path("readOnly").asBoolean() && !call.unseen().contains(name)) {
        if (owner != null && owner.by().equals(name)) kept.set(name, existing.get(name));
        return;
      }
      if (existing.has(name)) call.input().set(name, existing.get(name));
      kept.set(name, existing.get(name)); // null if there is none
    });
    call.unchanged(kept);
    call.prepareManagedOutputs(resource.managedOutputs());
    call.checkBeforeWrite(resource.numberedForCheck(call.input()));
    driven.handle(call);
    if (call.output() == null) throw Problem.notFound(id);
  }

  @Override
  protected void delete(Call<String, ObjectNode> call) {
    ObjectNode existing = existing(driven, call, call.input());
    call.checkBeforeWrite(existing);
    driven.handle(call);
    call.output(existing); // so that a hook after the delete sees what is gone
  }
}
