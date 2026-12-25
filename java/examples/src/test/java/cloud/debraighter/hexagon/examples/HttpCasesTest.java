package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.net.URI;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The Java build answers the shared cases of REST. With -Dconformance.write=true the test writes the answers
 * instead, for a person to review; the Node.js build must then give the same ones, see {@link HttpCasesNodeTest}.
 */
class HttpCasesTest {
  @TestFactory
  Stream<DynamicTest> theJavaBuildAnswersTheCases() throws IOException {
    return HttpCases.tests((weave, persons) -> {
      Server server = Start.start(weave, 0, "http-cases-" + UUID.randomUUID(), new InMemoryBroker(),
          persons == null ? null : InventedPersons.read(persons));
      return new HttpCases.Started() {
        @Override
        public URI uri() {
          return server.uri();
        }

        @Override
        public void close() {
          server.close();
        }
      };
    }, Boolean.getBoolean("conformance.write"));
  }
}
