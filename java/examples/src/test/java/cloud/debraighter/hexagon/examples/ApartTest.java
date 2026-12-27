package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.nats.client.Connection;
import io.nats.client.Nats;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Two packages that run apart at the NATS with JetStream that the variable NATS_URL names. */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
@EnabledIfEnvironmentVariable(named = ApartTest.BROKER, matches = ".+")
class ApartTest extends ApartSuite {
  static final String BROKER = "NATS_URL";

  @Override
  Connection broker() throws Exception {
    return Nats.connect(System.getenv(BROKER));
  }

  @Override
  Map<String, String> brokerVariables(Build build) {
    return Map.of("BROKER_URL", System.getenv(BROKER));
  }

  @ParameterizedTest(name = "orders in {0}, parcels in {1}")
  @CsvSource({"NODE,NODE", "JAVA,JAVA", "JAVA,NODE", "NODE,JAVA"})
  void oneAnswersTheOther(Build ordersBuild, Build parcelsBuild) throws Exception {
    stream("order.placed", "parcel.packed");
    Running parcels = start(parcelsBuild, "parcels", parcelsData);
    Running orders = start(ordersBuild, "orders", ordersData);
    order(orders, "tea");
    soon(parcels, "/parcels", "tea");
    soon(orders, "/orders", "tea confirmed");
    // The broker has no stream for the channel that orders hides, so its message stayed in the process.
    soon(orders, "/notes", "tea");

    // Nobody receives for a while, and then two instances do, which handle each message once.
    parcels.stop();
    order(orders, "rum");
    order(orders, "nut");
    soon(orders, "/orders", "nut placed", "rum placed", "tea confirmed");
    Running first = start(parcelsBuild, "parcels", parcelsData);
    Running second = start(parcelsBuild, "parcels", parcelsData);
    soon(first, "/parcels", "nut", "rum", "tea");
    soon(orders, "/orders", "nut confirmed", "rum confirmed", "tea confirmed");
    soon(second, "/parcels", "nut", "rum", "tea");
    for (Running one : List.of(orders, first, second)) one.stop();
    assertEquals(0, Postgres.setAside(parcelsData));
  }

  @ParameterizedTest
  @EnumSource
  void doesNotStartWithoutAStreamForEveryChannel(Build build) throws Exception {
    stream("order.placed");
    Running orders = start(build, "orders", ordersData);
    assertTrue(orders.process().waitFor(SECONDS_TO_END, TimeUnit.SECONDS));
    Thread.sleep(LOOK_MILLISECONDS);
    assertEquals(1, orders.process().exitValue(), orders.log().toString());
    assertTrue(orders.log().toString().contains(
        "The broker does not fit the application:\n- the broker has no stream for the channel " + own + ".parcel.packed\n"), orders.log().toString());
  }
}
