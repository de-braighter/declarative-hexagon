package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.nats.client.Connection;
import io.nats.client.Nats;
import io.nats.client.Options;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A broker that asks for a password and speaks TLS with a certificate of its own authority. The variable NATS_SECURED
 * names the folder of conformance/messages/secured/make.sh in which this broker runs.
 */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
@EnabledIfEnvironmentVariable(named = SecuredBrokerTest.FOLDER, matches = ".+")
class SecuredBrokerTest extends ApartSuite {
  static final String FOLDER = "NATS_SECURED";
  private static final String USER = "hexagon";
  private static final String PASSWORD = "a password";
  /** The certificate names localhost and no address, so the second one is of a broker that is not the one meant. */
  private static final String ADDRESS = "tls://localhost:4223";
  private static final String ADDRESS_OF_NO_CERTIFICATE = "tls://127.0.0.1:4223";
  private static final int COULD_NOT_RUN = 1;

  /** What a test changes in the variables of the application. */
  private final Map<String, String> changed = new HashMap<>();
  private boolean trusts = true;

  private static String file(String name) {
    return Path.of(System.getenv(FOLDER), name).toAbsolutePath().toString();
  }

  @Override
  Connection broker() throws Exception {
    return Nats.connect(new Options.Builder().server(ADDRESS).userInfo(USER, PASSWORD)
        .truststorePath(file("authority.p12")).truststorePassword("changeit".toCharArray()).build());
  }

  @Override
  Map<String, String> brokerVariables(Build build) {
    Map<String, String> variables = new HashMap<>(Map.of("BROKER_URL", ADDRESS, "BROKER_USER", USER, "BROKER_PASSWORD", PASSWORD));
    if (trusts) variables.putAll(trust(build));
    variables.putAll(changed);
    return variables;
  }

  /** How each build is told to trust the authority, as docs/running.md says. */
  private static Map<String, String> trust(Build build) {
    return build == Build.NODE ? Map.of("NODE_EXTRA_CA_CERTS", file("authority.pem"))
        : Map.of("JAVA_TOOL_OPTIONS", "-Djavax.net.ssl.trustStore=" + file("authority.p12") + " -Djavax.net.ssl.trustStorePassword=changeit");
  }

  @ParameterizedTest(name = "orders in {0}, parcels in {1}")
  @CsvSource({"NODE,JAVA", "JAVA,NODE"})
  void oneAnswersTheOther(Build ordersBuild, Build parcelsBuild) throws Exception {
    stream("order.placed", "parcel.packed");
    Running parcels = start(parcelsBuild, "parcels", parcelsData);
    Running orders = start(ordersBuild, "orders", ordersData);
    order(orders, "tea");
    soon(parcels, "/parcels", "tea");
    soon(orders, "/orders", "tea confirmed");
    for (Running one : new Running[] {orders, parcels}) one.stop();
  }

  @ParameterizedTest
  @EnumSource
  void refusesAWrongPasswordWithoutRepeatingIt(Build build) throws Exception {
    changed.put("BROKER_PASSWORD", "not-the-password");
    String log = logOfARefusedStart(build);
    assertTrue(log.contains("The broker cannot be reached: "), log);
    assertTrue(log.toLowerCase().contains("authorization violation"), log);
    assertFalse(log.contains("not-the-password"), log);
  }

  @ParameterizedTest
  @EnumSource
  void refusesACertificateOfAnUnknownAuthority(Build build) throws Exception {
    trusts = false;
    // The words are those of each runtime.
    refusesFor("unable to find valid certification path|unable to verify the first certificate", logOfARefusedStart(build));
  }

  @ParameterizedTest
  @EnumSource
  void refusesACertificateOfAnotherName(Build build) throws Exception {
    changed.put("BROKER_URL", ADDRESS_OF_NO_CERTIFICATE);
    refusesFor("No subject alternative names|does not match certificate", logOfARefusedStart(build));
  }

  private static void refusesFor(String reason, String log) {
    assertTrue(Pattern.compile("The broker cannot be reached: .*(" + reason + ")").matcher(log).find(), log);
    assertFalse(log.contains("The broker is away"), log);
  }

  /** What an application wrote that has a stream for every channel and did not start all the same. */
  private String logOfARefusedStart(Build build) throws Exception {
    stream("order.placed", "parcel.packed");
    Running orders = start(build, "orders", ordersData);
    assertTrue(orders.process().waitFor(SECONDS_TO_END, TimeUnit.SECONDS), orders.log().toString());
    Thread.sleep(LOOK_MILLISECONDS);
    String log = orders.log().toString();
    assertEquals(COULD_NOT_RUN, orders.process().exitValue(), log);
    return log;
  }
}
