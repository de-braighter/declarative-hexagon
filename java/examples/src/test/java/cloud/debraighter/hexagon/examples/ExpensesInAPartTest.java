package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;
import java.nio.file.Path;
import java.util.UUID;

/** The suite of the expenses against the Java build with the expenses as a part: a wrapper changes nothing for a person. */
class ExpensesInAPartTest extends InventedPersonsSuite {
  private InventedPersons invented;
  private Server server;

  @Override
  URI start(Path weave) throws Exception {
    invented = InventedPersons.read(EXPENSES.resolve("persons.yaml"));
    var plain = Start.registries(UUID.randomUUID().toString(), new InMemoryBroker());
    server = new Server(0, Weaver.application(Wrapped.file(weave, ""),
        part -> part.isEmpty() ? plain.apply(part).signIn(invented) : plain.apply(part).with(witness())));
    return server.uri();
  }

  @Override
  String startAddress() {
    return invented.start();
  }

  @Override
  void stop() {
    server.close();
  }
}
