package cloud.debraighter.hexagon.examples;

import java.io.IOException;
import java.net.URI;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** The Node.js build, started as a process on the test's broker, must give the answers to the shared cases of messages. */
class MessageCasesNodeTest {
  @TestFactory
  Stream<DynamicTest> theNodeBuildAnswersTheCasesAsJavaDoes() throws IOException {
    return MessageCases.tests((weave, broker) -> {
      NodeProcess node = NodeProcess.start(weave, broker);
      return new HttpCases.Started() {
        @Override
        public URI uri() {
          return node.uri();
        }

        @Override
        public void close() throws InterruptedException {
          node.close();
        }
      };
    }, false);
  }
}
