package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.mcp.McpDoor;
import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.ProcessBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.security.OpenIdSignIn;
import cloud.debraighter.hexagon.security.Provider;
import cloud.debraighter.hexagon.sql.OwnTables;
import cloud.debraighter.hexagon.ui.UiPages;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/** A package that takes calls. It says how it is from the first moment on, also while it changes its data. */
final class RunningPackage {
  private final RunSettings settings;
  private final List<OwnTables> tables = new CopyOnWriteArrayList<>();
  private final Health health;
  private final Server server;
  private volatile boolean ready;

  /** Listens for calls once the data is ready. */
  RunningPackage(PackageFolder found, RunSettings settings, RunLog log) throws IOException, WrongPackage {
    this.settings = settings;
    List<Aspect> more = aspects(found, settings);
    check(found, more);
    health = settings.healthPort() == null ? null : new Health(place(settings.healthPort()),
        () -> tables.stream().allMatch(OwnTables::isCurrent), () -> ready);
    try {
      server = start(found, more, log);
    } catch (IOException | RuntimeException e) {
      if (health != null) health.close();
      throw e;
    }
    ready = true;
  }

  URI uri() {
    return server.uri();
  }

  /** Ends the calls under way and then the application. Answers whether every call came to its end in time. */
  boolean stop() throws InterruptedException {
    ready = false;
    boolean complete = server.stop(Duration.ofSeconds(settings.stopSeconds()));
    if (health != null) health.close();
    return complete;
  }

  /** What the application has beyond the usual. */
  private static List<Aspect> aspects(PackageFolder found, RunSettings settings) throws IOException, WrongPackage {
    List<Aspect> more = new ArrayList<>();
    Provider provider = Provider.of(settings.start());
    if (provider != null) {
      OpenIdSignIn signIn = new OpenIdSignIn(provider);
      more.add(registry -> registry.signIn(signIn));
    }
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
      Weaver.check(found.weave(), registries(Database.named("check"), new ProcessBroker(said -> {}), more, opened -> {}, said -> {}));
    } catch (IOException | IllegalArgumentException e) {
      throw new WrongPackage(e.getMessage());
    }
  }

  private Server start(PackageFolder found, List<Aspect> more, RunLog log) throws IOException {
    Database database = Database.of(settings.start(), Provider.of(settings.start()) != null);
    log.info(database.lasts() ? "The data goes to " + database : "The data lives in memory and is gone when the application ends");
    Weaver.Application application = Weaver.application(found.weave(),
        registries(database, new ProcessBroker(log::info), more, tables::add, log::info));
    try {
      return new Server(place(settings.port()), application,
          settings.publicAddress() == null ? null : URI.create(settings.publicAddress()));
    } catch (IOException | RuntimeException e) {
      application.close();
      throw e;
    }
  }

  private static Function<String, Registry> registries(Database database, Broker broker, List<Aspect> more,
      Consumer<OwnTables> opened, Consumer<String> says) {
    Function<String, Registry> registries = Start.registries(database, broker, opened, says);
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
