package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;

/** CRUD and actions side by side on one resource. Each call goes to the one that offers it, hooks included. */
final class UseCases extends Part {
  private final Part crud;
  private final Part actions;

  UseCases(Resource resource, Part crud, Part actions) {
    super(resource, null); // a signpost, not a part: it has no hooks of its own
    this.crud = crud;
    this.actions = actions;
  }

  @Override
  protected void list(Call<Query, Page> call) {
    crud.handle(call);
  }

  @Override
  protected void create(Call<ObjectNode, ObjectNode> call) {
    crud.handle(call);
  }

  @Override
  protected void read(Call<String, ObjectNode> call) {
    crud.handle(call);
  }

  @Override
  protected void update(Call<ObjectNode, ObjectNode> call) {
    crud.handle(call);
  }

  @Override
  protected void delete(Call<String, ObjectNode> call) {
    crud.handle(call);
  }

  @Override
  protected void act(Call<String, ObjectNode> call) {
    actions.handle(call);
  }
}
