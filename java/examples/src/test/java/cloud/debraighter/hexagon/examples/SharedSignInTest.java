package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;
import java.nio.file.Path;
import java.util.UUID;

/** Two parts under one sign-in against the Java build. */
class SharedSignInTest extends SharedSignInSuite {
  @Override
  Running start(Path weave) throws Exception {
    InventedPersons invented = InventedPersons.read(PERSONS);
    var plain = Start.registries(UUID.randomUUID().toString(), new InMemoryBroker());
    Server server = new Server(0,
        Weaver.application(weave, part -> part.isEmpty() ? plain.apply(part).signIn(invented) : plain.apply(part)));
    return new Running() {
      @Override
      public URI uri() {
        return server.uri();
      }

      @Override
      public String signIn() {
        return invented.start();
      }

      @Override
      public void close() {
        server.close();
      }
    };
  }
}
