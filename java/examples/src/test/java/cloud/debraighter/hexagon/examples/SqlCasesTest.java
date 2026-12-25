package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * The Java build must give the answers to the shared cases of the SQL store, also on a database that it made
 * itself before. With {@code -Dconformance.write=true} it writes them instead, for a person to review.
 */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
class SqlCasesTest {
  static final SqlCases.Starter JAVA = (weave, address) -> {
    PrintStream console = System.out;
    ByteArrayOutputStream heard = new ByteArrayOutputStream();
    System.setOut(new PrintStream(heard, true, StandardCharsets.UTF_8));
    Server server;
    try {
      server = Start.start(weave, 0, address, new InMemoryBroker());
    } finally {
      System.setOut(console);
    }
    return new Started(server, heard.toString(StandardCharsets.UTF_8).lines().toList());
  };

  /** The Java build in this process, with what its start said. */
  private record Started(Server server, List<String> said) implements HttpCases.Started, SqlCases.Saying {
    @Override
    public URI uri() {
      return server.uri();
    }

    @Override
    public void close() {
      server.close();
    }
  }

  @TestFactory
  Stream<DynamicTest> theJavaBuildAnswersTheCases() throws IOException {
    return SqlCases.tests(JAVA, JAVA, Boolean.getBoolean("conformance.write"));
  }
}
