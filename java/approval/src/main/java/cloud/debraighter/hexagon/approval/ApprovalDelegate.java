package cloud.debraighter.hexagon.approval;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Question;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.RulesOnActions;
import cloud.debraighter.hexagon.StoredSnapshot;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/** The use cases for every action, such as approve: load the item, check its state, change it, take over the input, save. */
public class ApprovalDelegate extends Part implements RulesOnActions {
  private final Part driven;

  public ApprovalDelegate(Resource resource, Part driven) {
    super(resource, Hook.Layer.USECASE);
    this.driven = driven;
    if (!resource.managedOutputs().isEmpty() && !(driven instanceof StoredSnapshot.Reader)) {
      throw new IllegalArgumentException(resource.path() + ": managed values need a store that supports conditional updates");
    }
  }

  public static Aspect aspect() {
    return registry -> registry.actions(ApprovalDelegate::new);
  }

  @Override
  protected void prepare(Call<?, ?> call) {
    latest(driven, call, (String) call.input());
  }

  @Override
  protected void act(Call<String, ObjectNode> call) {
    String action = call.operation().segment();
    Resource.Transition transition = resource.actions().get(action);
    boolean managed = !resource.managedOutputs().isEmpty();
    StoredSnapshot snapshot = managed ? ((StoredSnapshot.Reader) driven).snapshot(call.input()) : null;
    if (managed && snapshot == null) throw Problem.notFound(call.input());
    ObjectNode item = managed ? snapshot.item() : existing(driven, call, call.input());
    String state = item.path(resource.state()).asText();
    if (!transition.from().contains(state)) {
      throw Problem.conflict("'" + action + "' is not allowed in state '" + state + "'");
    }
    ObjectNode found = item.objectNode();
    resource.properties().keySet().forEach(name -> found.set(name, item.get(name))); // null if there is none
    List<Question.Answered> asked = resource.judge(call.operation(), found, call.arguments(),
        driven instanceof Question.Answers answers ? answers : null);
    item.put(resource.state(), transition.to());
    // What is not given is empty afterwards. An older value would look as if it belonged to this action.
    transition.set().forEach((property, input) -> {
      JsonNode value = call.arguments() == null ? null : call.arguments().get(input);
      if (value == null || value.isNull()) item.remove(property); else item.set(property, value);
    });
    Call<ObjectNode, ObjectNode> update = Call.of(Operation.UPDATE, item).unchanged(found).expected(call.expected())
        .person(call.person()).asked(asked);
    if (managed) {
      update.stored(snapshot);
      update.prepareManagedOutputs(resource.managedOutputs());
    }
    call.checkBeforeWrite(resource.numberedForCheck(item));
    driven.handle(update);
    if (update.output() == null) throw Problem.notFound(call.input());
    // What was written, also if a hook of the store has replaced the item on its way.
    call.output(managed ? update.output() : update.input());
  }
}
