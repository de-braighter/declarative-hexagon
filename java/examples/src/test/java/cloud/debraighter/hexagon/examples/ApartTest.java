package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.start.Run;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.nats.client.Connection;
import io.nats.client.Nats;
import io.nats.client.api.StorageType;
import io.nats.client.api.StreamConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Two packages that run apart and talk through NATS, each in either build: orders asks parcels for a parcel, and
 * parcels tells orders that it is packed. The variable NATS_URL names a NATS with JetStream.
 */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
@EnabledIfEnvironmentVariable(named = ApartTest.BROKER, matches = ".+")
class ApartTest {
  static final String BROKER = "NATS_URL";
  private static final Path PACKAGES = Path.of("../../conformance/messages/fixtures/apart");
  private static final Path NODE_RUN = Path.of("../../node/start/src/run/main.ts");
  private static final Duration PATIENCE = Duration.ofSeconds(20);
  private static final long LOOK_MILLISECONDS = 50;
  private static final long SECONDS_TO_END = 30;

  enum Build { JAVA, NODE }

  @TempDir
  Path folder;
  private final HttpClient client = HttpClient.newHttpClient();
  private final List<Running> running = new ArrayList<>();
  /** Channels of its own, so that tests may share a broker. */
  private final String own = "test" + UUID.randomUUID().toString().replace("-", "");
  private final String ordersData = Postgres.schema();
  private final String parcelsData = Postgres.schema();
  private Connection broker;

  /** An instance of an application, as a process of its own. */
  private record Running(Process process, URI address, StringBuffer log) {
    void stop() throws InterruptedException {
      process.destroy();
      assertTrue(process.waitFor(SECONDS_TO_END, TimeUnit.SECONDS), "still runs: " + log);
      assertEquals(0, process.exitValue(), log.toString());
    }
  }

  @BeforeEach
  void pack() throws Exception {
    for (String application : List.of("orders", "parcels")) {
      Path target = Files.createDirectories(folder.resolve(application));
      for (String file : List.of("package.yaml", "weave.yaml", "openapi.yaml", "asyncapi.yaml")) {
        Files.writeString(target.resolve(file), Files.readString(PACKAGES.resolve(application).resolve(file))
            .replaceAll("(order|parcel)\\.(placed|packed|noted)", own + ".$1.$2"));
      }
    }
    broker = Nats.connect(System.getenv(BROKER));
  }

  @AfterEach
  void end() throws Exception {
    running.forEach(one -> one.process().destroyForcibly());
    if (broker.jetStreamManagement().getStreamNames().contains(own)) broker.jetStreamManagement().deleteStream(own);
    broker.close();
  }

  private void stream(String... channels) throws Exception {
    broker.jetStreamManagement().addStream(StreamConfiguration.builder().name(own).storageType(StorageType.Memory)
        .subjects(StreamSupport.stream(List.of(channels).spliterator(), false).map(channel -> own + "." + channel).toList()).build());
  }

  private Running start(Build build, String application, String data) throws IOException {
    Path packed = folder.resolve(application);
    ProcessBuilder builder = build == Build.NODE
        ? new ProcessBuilder(System.getenv().getOrDefault("HEXAGON_NODE", "node"), NODE_RUN.toString(), packed.toString())
        : new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-cp", System.getProperty("java.class.path"), Run.class.getName(), packed.toString());
    builder.environment().putAll(Map.of("PORT", "0", "DATABASE_URL", data, "BROKER_URL", System.getenv(BROKER)));
    Process process = builder.start();
    StringBuffer log = new StringBuffer();
    Thread.ofVirtual().start(() -> process.errorReader().lines().forEach(line -> log.append(line).append('\n')));
    String line = process.inputReader().readLine();
    Running one = new Running(process, line == null ? null : URI.create(line.substring("listening ".length())), log);
    running.add(one);
    return one;
  }

  private void order(Running orders, String article) throws Exception {
    var answer = client.send(HttpRequest.newBuilder(orders.address().resolve("/orders")).header("Content-Type", "application/json")
        .POST(BodyPublishers.ofString("{\"article\":\"" + article + "\"}")).build(), BodyHandlers.ofString());
    assertEquals(201, answer.statusCode(), answer.body());
  }

  /** Looks again and again until the path has these items, sorted, or until the patience ends. */
  private void soon(Running one, String path, String... items) throws Exception {
    long end = System.nanoTime() + PATIENCE.toNanos();
    while (System.nanoTime() < end && !items(one, path).equals(List.of(items))) Thread.sleep(LOOK_MILLISECONDS);
    assertEquals(List.of(items), items(one, path), one.log().toString());
  }

  private List<String> items(Running one, String path) throws Exception {
    var answer = client.send(HttpRequest.newBuilder(one.address().resolve(path)).build(), BodyHandlers.ofString());
    return StreamSupport.stream(new ObjectMapper().readTree(answer.body()).spliterator(), false)
        .map(item -> (item.path("article").asText() + " " + item.path("status").asText()).strip()).sorted().toList();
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
