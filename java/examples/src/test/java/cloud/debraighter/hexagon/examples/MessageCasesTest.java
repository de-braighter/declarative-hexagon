package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The Java build must give the answers to the shared cases of messages. With {@code -Dconformance.write=true} it
 * writes them instead, for a person to review before they are committed.
 */
class MessageCasesTest {
  private static final AtomicInteger STARTS = new AtomicInteger();

  @TestFactory
  Stream<DynamicTest> theJavaBuildAnswersTheCases() throws IOException {
    return MessageCases.tests((weave, broker) -> {
      var server = Start.start(weave, 0, "message-cases-" + STARTS.incrementAndGet(), broker);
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
