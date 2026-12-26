package cloud.debraighter.hexagon.messages;

import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The use cases of a resource that sends: a change and its message are stored in one transaction, and then the message goes out. */
final class SendingUseCases extends Part {
  /** What the call under way in this thread has kept, once it is the outermost one. */
  private static final ThreadLocal<List<Message>> KEPT = new ThreadLocal<>();

  private final Part useCases;
  private final Set<Operation<?, ?>> sending;
  private final Post post;

  SendingUseCases(Resource resource, Part useCases, Post post) {
    super(resource, null); // it has no hooks of its own
    this.useCases = useCases;
    this.sending = resource.send().keySet();
    this.post = post;
  }

  /** Keeps a message in the transaction under way. */
  static void keep(Message message, Post post) {
    post.postbox().keep(message);
    post.postbox().afterCommit(post::wake);
    if (KEPT.get() != null) KEPT.get().add(message);
  }

  @Override
  protected void list(Call<Query, Page> call) {
    useCases.handle(call);
  }

  @Override
  protected void create(Call<ObjectNode, ObjectNode> call) {
    send(call);
  }

  @Override
  protected void read(Call<String, ObjectNode> call) {
    useCases.handle(call);
  }

  @Override
  protected void update(Call<ObjectNode, ObjectNode> call) {
    send(call);
  }

  @Override
  protected void delete(Call<String, ObjectNode> call) {
    send(call);
  }

  @Override
  protected void act(Call<String, ObjectNode> call) {
    send(call);
  }

  private void send(Call<?, ?> call) {
    // A change inside another one waits for nothing: its message goes out once the outermost change is stored.
    if (!sending.contains(call.operation()) || post.postbox().isInTransaction()) {
      useCases.handle(call);
      return;
    }
    List<Message> kept = new ArrayList<>();
    KEPT.set(kept);
    try {
      post.postbox().transact(() -> useCases.handle(call));
    } finally {
      KEPT.remove();
    }
    kept.stream().filter(message -> post.broker().isInProcess(message.channel())).forEach(post::await);
  }
}
