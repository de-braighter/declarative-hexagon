package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Today;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.mcp.McpDoor;
import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.ProcessBroker;
import cloud.debraighter.hexagon.messages.RoutedBroker;
import cloud.debraighter.hexagon.nats.NatsAddress;
import cloud.debraighter.hexagon.nats.NatsBroker;
import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.security.OpenIdSignIn;
import cloud.debraighter.hexagon.security.Provider;
import cloud.debraighter.hexagon.sql.OwnTables;
import cloud.debraighter.hexagon.ui.UiPages;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/** A package that takes calls. It says how it is from the first moment on, also while it changes its data. */
final class RunningPackage {
  /** The end itself takes a moment, also with nothing under way and no second to stop. */
  private static final Duration CLOSING = Duration.ofSeconds(3);

  private final RunSettings settings;
  private final List<OwnTables> tables = new CopyOnWriteArrayList<>();
  private final Health health;
  private final SignIn signIn;
  private final NatsBroker outside;
  private final Broker broker;
  private final Server server;
  private volatile boolean ready;

  /** Listens for calls once the data is ready. */
  RunningPackage(PackageFolder found, RunSettings settings, RunLog log) throws IOException, WrongPackage {
    this.settings = settings;
    Provider provider = Provider.of(settings.start());
    signIn = provider == null ? null : new OpenIdSignIn(provider);
    List<Aspect> more = aspects(found, signIn);
    more.add(registry -> registry.today(Today.of(settings.start())));
    check(found, more);
    health = settings.healthPort() == null ? null : new Health(place(settings.healthPort()),
        () -> tables.stream().allMatch(OwnTables::isCurrent), () -> ready);
    NatsBroker reached = null;
    try {
      NatsAddress address = NatsAddress.of(settings.start());
      reached = address == null ? null : NatsBroker.connect(address, found.manifest().name(), log::info);
      Broker inside = new ProcessBroker(log::info);
      broker = reached == null ? inside : new RoutedBroker(inside, reached);
      server = start(found, more, log);
    } catch (IOException | RuntimeException e) {
      if (reached != null) reached.close();
      if (health != null) health.close();
      throw e;
    }
    outside = reached;
    ready = true;
  }

  URI uri() {
    return server.uri();
  }

  /**
   * Ends the calls and the messages under way and then the application. Answers whether all came to their end in time.
   */
  boolean stop() throws InterruptedException {
    ready = false;
    long end = System.nanoTime() + Duration.ofSeconds(settings.stopSeconds()).toNanos();
    Thread receiving = Thread.ofVirtual().start(broker::stop);
    // Ends the calls while the messages end, and closes the application only after both.
    boolean complete = server.finish(left(end)) && receiving.join(toClose(end)) && closed(toClose(end));
    if (health != null) health.close();
    return complete;
  }

  /** The kept messages stop with the application, and a receiver that hangs must not keep the process. */
  private boolean closed(Duration patience) throws InterruptedException {
    return Thread.ofPlatform().daemon().start(() -> {
      server.close();
      if (outside != null) outside.close();
    }).join(patience);
  }

  private static Duration toClose(long end) {
    return left(end).compareTo(CLOSING) < 0 ? CLOSING : left(end);
  }

  private static Duration left(long end) {
    return Duration.ofNanos(Math.max(0, end - System.nanoTime()));
  }

  /** What the application has beyond the usual. */
  private static List<Aspect> aspects(PackageFolder found, SignIn signIn) throws IOException, WrongPackage {
    List<Aspect> more = new ArrayList<>();
    if (signIn != null) more.add(registry -> registry.signIn(signIn));
    if (found.manifest().agents()) more.add(McpDoor.aspect());
    if (found.page() != null) {
      try {
        more.add(UiPages.aspect(found.page()));
      } catch (IllegalArgumentException e) {
        throw new WrongPackage(e.getMessage());
      }
    }
    return more;
  }

  /** Finds the mistakes of the files before anything has started. What goes wrong later, another try may cure. */
  private static void check(PackageFolder found, List<Aspect> more) throws WrongPackage {
    try {
      Weaver.check(found.weave(), Start.offers(), registries(found.weave(), Database.named("check"), new ProcessBroker(said -> {}), more, opened -> {}, said -> {}));
    } catch (IOException | IllegalArgumentException e) {
      throw new WrongPackage(e.getMessage());
    }
  }

  private Server start(PackageFolder found, List<Aspect> more, RunLog log) throws IOException {
    Database database = Database.of(settings.start(), signIn != null);
    log.info(database.lasts() ? "The data goes to " + database : "The data lives in memory and is gone when the application ends");
    Weaver.Application application = Weaver.application(found.weave(), Start.offers(!(broker instanceof RoutedBroker), signIn),
        registries(found.weave(), database, broker, more, tables::add, log::info));
    try {
      Weaver.deprecations(found.weave()).forEach(log::info);
      broker.start();
      return new Server(place(settings.port()), application,
          settings.publicAddress() == null ? null : URI.create(settings.publicAddress()),
          settings.maxRequestBytes() == null ? RestEndpoint.DEFAULT_MAX_REQUEST_BYTES : settings.maxRequestBytes());
    } catch (IOException | RuntimeException e) {
      application.close();
      throw e;
    }
  }

  private static Function<String, Registry> registries(Path weave, Database database, Broker broker, List<Aspect> more,
      Consumer<OwnTables> opened, Consumer<String> says) throws IOException {
    Function<String, Registry> registries = Start.registries(weave, database, broker, opened, says);
    return part -> {
      Registry registry = registries.apply(part);
      if (part.isEmpty()) more.forEach(registry::with);
      return registry;
    };
  }

  private InetSocketAddress place(int port) {
    return settings.listen().equals(RunSettings.ALL) ? new InetSocketAddress(port)
        : new InetSocketAddress(InetAddress.getLoopbackAddress(), port);
  }
}
