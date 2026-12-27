package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.mcp.McpDoor;
import java.util.List;
import java.util.Map;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.security.OpenIdSignIn;
import cloud.debraighter.hexagon.security.Provider;
import cloud.debraighter.hexagon.start.Start;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The Java build answers the shared cases of the sign-in. With -Dconformance.write=true the test writes the answers
 * instead, for a person to review; the Node.js build must then give the same ones, see {@link SignInCasesNodeTest}.
 */
class SignInCasesTest {
  @TestFactory
  Stream<DynamicTest> theJavaBuildAnswersTheCases() throws IOException {
    return SignInCases.tests(SignInCasesTest::start, Boolean.getBoolean("conformance.write"));
  }

  /** Starts in this process, and hears what it writes meanwhile, as the application writes to its own streams. */
  private static SignInCases.Started start(String issuer, URI address) throws IOException {
    PrintStream out = System.out;
    PrintStream err = System.err;
    ByteArrayOutputStream log = new ByteArrayOutputStream();
    PrintStream heard = new PrintStream(log, true, StandardCharsets.UTF_8);
    System.setOut(heard);
    System.setErr(heard);
    try {
      var signIn = new OpenIdSignIn(Provider.of(Map.of(
          "SIGN_IN_ISSUER", issuer,
          "SIGN_IN_CLIENT", SignInProvider.CLIENT,
          "SIGN_IN_SECRET", SignInProvider.SECRET,
          "SIGN_IN_ROLES", "realm_access.roles",
          "SIGN_IN_ADDRESS", address.toString(),
          "SIGN_IN_PROGRAMS", SignInCases.PROGRAMS)));
      Server server = Start.start(SignInCases.EXPENSES, address.getPort(), UUID.randomUUID().toString(),
          new InMemoryBroker(), signIn, List.of(McpDoor.aspect()));
      return new SignInCases.Started() {
        @Override
        public String log() {
          return log.toString(StandardCharsets.UTF_8);
        }

        @Override
        public void close() {
          server.close();
          System.setOut(out);
          System.setErr(err);
        }
      };
    } catch (IOException | RuntimeException refused) {
      System.setOut(out);
      System.setErr(err);
      throw refused;
    }
  }
}
