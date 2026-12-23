package cloud.debraighter.hexagon.library;

import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Path;

/**
 * The library, declared: books and members, loans with their approval, and events. This class is
 * all the handwritten code there is.
 */
public final class Library {
  private Library() {}

  public static void main(String[] args) throws IOException {
    Server server = start(8080, Path.of("../example/library/weave.yaml"), "library", new InMemoryBroker());
    System.out.println("Listening on " + server.uri());
  }

  public static Server start(int port, Path weaveFile, String database, Broker broker) throws IOException {
    return new Server(port, Weaver.application(weaveFile, registry(database, broker)));
  }

  /** Every aspect, and the rule. */
  public static Registry registry(String database, Broker broker) {
    return Start.registry(database, broker)
        .hook("atMostFourWeeks", ObjectNode.class, ObjectNode.class, Library::atMostFourWeeks);
  }

  /** The business rule of this library. */
  static void atMostFourWeeks(Call<ObjectNode, ObjectNode> call) {
    if (call.input().path("days").asLong() > 28) {
      throw Problem.ruleViolated("A loan runs for at most 28 days");
    }
  }
}
