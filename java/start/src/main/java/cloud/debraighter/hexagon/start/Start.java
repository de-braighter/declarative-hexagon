package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Agreement;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Today;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Catalogue;
import cloud.debraighter.hexagon.Description;
import cloud.debraighter.hexagon.Kit;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.documents.DeclaredDocuments;
import cloud.debraighter.hexagon.mcp.McpDoor;
import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.messages.MessageDelegate;
import cloud.debraighter.hexagon.messages.Post;
import cloud.debraighter.hexagon.messages.ProcessBroker;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.security.OpenIdSignIn;
import cloud.debraighter.hexagon.security.Provider;
import cloud.debraighter.hexagon.sql.OwnTables;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import cloud.debraighter.hexagon.ui.UiPages;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.h2.jdbcx.JdbcDataSource;

/**
 * Starts any weave file. An application without special cases has no code of its own: its
 * contracts and its weave file are all there is.
 */
public final class Start {
  private static final String DATABASE_IN_MEMORY = "database in memory";
  private static final String BROKER_INSIDE = "broker in the process";
  private static final String INVENTED_PERSONS = "invented persons";
  private static final String PROVIDER = "provider of OpenID Connect";

  private Start() {}

  private static final String USAGE = "Usage: Start weave.yaml [port] [--persons persons.yaml] [--mcp] [--page folder], or Start --check weave.yaml,\n"
      + "or Start --scenarios scenarios.yaml weave.yaml, or Start --fits weave.yaml other-weave.yaml, or Start --kit weave.yaml catalogue.yaml new-weave.yaml";

  public static void main(String[] args) throws IOException {
    if (args.length == 4 && args[0].equals("--kit")) {
      kit(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]));
      return;
    }
    String task = args.length == 0 ? "" : args[0];
    if (args.length < (task.equals("--check") ? 2 : task.equals("--scenarios") || task.equals("--fits") ? 3 : 1)) {
      System.err.println(USAGE);
      return;
    }
    if (task.equals("--check")) System.exit(check(Path.of(args[1])) ? 0 : 1);
    if (task.equals("--scenarios")) System.exit(scenarios(Path.of(args[1]), Path.of(args[2])) ? 0 : 1);
    if (task.equals("--fits")) System.exit(fits(Path.of(args[1]), Path.of(args[2])) ? 0 : 1);
    List<String> rest = new ArrayList<>(List.of(args).subList(1, args.length));
    Provider provider = Provider.of(System.getenv());
    SignIn signIn = provider == null ? null : new OpenIdSignIn(provider);
    int named = rest.indexOf("--persons");
    if (named >= 0) {
      if (signIn != null) throw new IllegalArgumentException("Either persons sign in at a provider, or they are invented");
      signIn = InventedPersons.read(Path.of(rest.get(named + 1)));
      rest.subList(named, named + 2).clear();
      System.out.println("The persons are invented: whoever knows the key can be any of them");
    }
    Supplier<LocalDate> today = Today.of(System.getenv());
    List<Aspect> more = new ArrayList<>(List.of(registry -> registry.today(today)));
    boolean agents = rest.remove("--mcp");
    if (agents) more.add(McpDoor.aspect());
    int page = rest.indexOf("--page");
    if (page >= 0) {
      more.add(UiPages.aspect(Path.of(rest.get(page + 1))));
      rest.subList(page, page + 2).clear();
    }
    Database database = Database.of(System.getenv(), provider != null);
    System.out.println(database.lasts() ? "The data goes to " + database
        : "The data lives in memory and is gone when the application ends");
    int port = rest.isEmpty() ? 8080 : Integer.parseInt(rest.getFirst());
    Server server = start(Path.of(args[0]), port, database, new ProcessBroker(System.err::println), signIn, more);
    Weaver.deprecations(Path.of(args[0])).forEach(System.out::println);
    System.out.println("Listening on " + server.uri() + (signIn instanceof InventedPersons persons ? persons.start() : ""));
    if (agents) {
      System.out.println("Agents find their tools at " + (provider == null ? server.uri() : provider.address()) + McpDoor.PATH + (signIn instanceof InventedPersons persons
          ? ", and act for a person with the header Authorization: " + persons.bearer("NAME")
          : provider != null ? ", and act for a person with an access token of the provider for this address" : ""));
    }
  }

  public static Server start(Path weaveFile, int port, String database, Broker broker) throws IOException {
    return start(weaveFile, port, database, broker, null);
  }

  /** @param signIn for a contract that asks for persons, or null */
  public static Server start(Path weaveFile, int port, String database, Broker broker, SignIn signIn) throws IOException {
    return start(weaveFile, port, Database.named(database), broker, signIn, List.of());
  }

  /** @param more what the application has beyond the usual, such as a door for agents or another page */
  public static Server start(Path weaveFile, int port, String database, Broker broker, SignIn signIn, List<Aspect> more) throws IOException {
    return start(weaveFile, port, Database.named(database), broker, signIn, more);
  }

  private static Server start(Path weaveFile, int port, Database database, Broker broker, SignIn signIn, List<Aspect> more) throws IOException {
    Function<String, Registry> registries = registries(weaveFile, database, broker, tables -> {}, System.out::println);
    Weaver.Application application = Weaver.application(weaveFile, offers(true, signIn), part -> {
      Registry registry = registries.apply(part);
      if (part.isEmpty()) more.forEach(registry.signIn(signIn)::with);
      return registry;
    });
    try {
      broker.start();
      return new Server(port, application);
    } catch (IOException | RuntimeException e) {
      application.close();
      throw e;
    }
  }

  /**
   * The registry of the application, and one for each part it is made of. Every part keeps a database of
   * its own, and all of them share the broker.
   */
  public static Function<String, Registry> registries(String database, Broker broker) {
    return registries(Database.named(database), broker);
  }

  private static Function<String, Registry> registries(Database database, Broker broker) {
    return registries(database, broker, tables -> {}, System.out::println);
  }

  /**
   * What a weave file can choose with set where a start of this module runs it: what the start brings anyway, and a
   * database in memory for a part whose data may be lost, also where the others keep theirs. The registries of the
   * start fill these places, so an offer adds nothing to them. These are all of them, for whoever only checks the
   * files and does not know the place where the application runs.
   */
  public static Catalogue offers() {
    return offers(true).offer(INVENTED_PERSONS, Description.SIGN_IN, part -> registry -> {})
        .offer(PROVIDER, Description.SIGN_IN, part -> registry -> {});
  }

  /**
   * What there is to choose where the application runs.
   *
   * @param brokerInside whether the process carries the messages. Where a broker outside does, nobody can choose the
   *     one in the process
   * @param signIn who knows the persons there, or null. A file that chooses another sign-in does not start
   */
  public static Catalogue offers(boolean brokerInside, SignIn signIn) {
    Catalogue offers = offers(brokerInside);
    if (signIn instanceof InventedPersons) offers.offer(INVENTED_PERSONS, Description.SIGN_IN, part -> registry -> {});
    if (signIn instanceof OpenIdSignIn) offers.offer(PROVIDER, Description.SIGN_IN, part -> registry -> {});
    return offers;
  }

  private static Catalogue offers(boolean brokerInside) {
    Catalogue offers = new Catalogue().offer("rest", Description.HTTP, part -> registry -> {})
        .offer(DATABASE_IN_MEMORY, Description.STORE, part -> registry -> {});
    return brokerInside ? offers.offer(BROKER_INSIDE, Description.BROKER, part -> registry -> {}) : offers;
  }

  /** The registries for a weave file, which may choose a database in memory for a part with set. */
  static Function<String, Registry> registries(Path weaveFile, Database database, Broker broker, Consumer<OwnTables> opened,
      Consumer<String> says) throws IOException {
    Set<String> inMemory = Weaver.storesSetTo(DATABASE_IN_MEMORY, weaveFile);
    Function<String, Registry> usual = registries(database, broker, opened, says);
    Function<String, Registry> memory = registries(Database.named("set-" + UUID.randomUUID()), broker, tables -> {}, says);
    return part -> (inMemory.contains(part) ? memory : usual).apply(part);
  }

  /**
   * @param opened hears of the tables of every part that a database server keeps
   * @param says hears what is worth knowing about the data
   */
  static Function<String, Registry> registries(Database database, Broker broker, Consumer<OwnTables> opened, Consumer<String> says) {
    return part -> part.isEmpty() ? part(part, database, broker, opened, says).with(UiPages.aspect())
        : part(part, database.part(part), broker, opened, says);
  }

  /**
   * What the weave file of an example can choose from with set: rest for http, a broker in the process, and
   * a database in memory, which every part gets as its own.
   */
  public static Catalogue catalogue(String database, Broker broker) {
    return new Catalogue()
        .offer("rest", Description.HTTP, part -> RestDelegate.aspect())
        .offer(BROKER_INSIDE, Description.BROKER, part -> MessageDelegate.aspect(broker))
        .offer(DATABASE_IN_MEMORY, Description.STORE, part -> {
          JdbcDataSource dataSource = new JdbcDataSource();
          dataSource.setURL("jdbc:h2:mem:" + database + "-" + part + ";DB_CLOSE_DELAY=-1");
          return SqlStoreDelegate.aspect(dataSource);
        });
  }

  /**
   * The same from a catalogue file. The file says what there is to choose and how it is set, and this gives
   * its blueprints their code: a database of H2 with an address, a user and a password.
   *
   * @param database kept apart from the databases of other runs in the same process
   */
  public static Catalogue catalogue(Path file, String database, Broker broker) throws IOException {
    return Catalogue.read(file)
        .offer("rest", Description.HTTP, part -> RestDelegate.aspect())
        .offer(BROKER_INSIDE, Description.BROKER, part -> MessageDelegate.aspect(broker))
        .blueprint("h2 database", (part, settings) -> {
          JdbcDataSource dataSource = new JdbcDataSource();
          dataSource.setURL("jdbc:h2:" + settings.get("address") + "-" + database + ";DB_CLOSE_DELAY=-1");
          dataSource.setUser(settings.get("user"));
          dataSource.setPassword(settings.get("password"));
          return SqlStoreDelegate.aspect(dataSource);
        });
  }

  /** The use cases every example needs, without anything that fills an open place. */
  public static Registry useCases() {
    return new Registry(CrudDelegate.aspect(), ApprovalDelegate.aspect(), new DeclaredDocuments().aspect());
  }

  /**
   * Writes the weave file of a place where the application runs: it wraps the application and sets every
   * open place for which the catalogue has exactly one thing ready. It says what is left to decide.
   */
  static Kit.Proposal kit(Path application, Path catalogueFile, Path target) throws IOException {
    Path folder = target.toAbsolutePath().normalize().getParent();
    Kit.Proposal proposal = Kit.propose(application, folder, catalogue(catalogueFile, "kit", new InMemoryBroker()));
    Files.createDirectories(folder);
    Files.writeString(target, proposal.weave());
    System.out.println("Wrote " + target);
    if (!proposal.questions().isEmpty()) System.out.println("Left to decide:");
    proposal.questions().forEach(question -> System.out.println("- " + question));
    return proposal;
  }

  /** Says what is wrong with a weave file and its contracts. Opens no port and no database. */
  static boolean check(Path weaveFile) {
    try {
      Weaver.check(weaveFile, offers(), registries("check", new InMemoryBroker()));
      System.out.println(weaveFile + ": no mistakes found");
      return true;
    } catch (IllegalArgumentException | IOException e) {
      System.err.println(e.getMessage());
      return false;
    }
  }

  /** Says whether two applications mean the same by the messages between them, read from their files alone. */
  static boolean fits(Path one, Path other) {
    try {
      Agreement agreement = Agreement.between(side(one), side(other));
      agreement.problems().forEach(System.out::println);
      if (agreement.problems().isEmpty()) {
        System.out.println(one + " and " + other + " agree on " + String.join(", ", agreement.shared()));
      }
      return agreement.problems().isEmpty();
    } catch (IllegalArgumentException | IOException e) {
      System.err.println(e.getMessage());
      return false;
    }
  }

  private static Agreement.Side side(Path weaveFile) throws IOException {
    return new Agreement.Side(weaveFile.toString(), Weaver.describe(weaveFile));
  }

  /** Runs scenarios, each against an empty application in memory, and says what came of them. */
  static boolean scenarios(Path file, Path weaveFile) {
    try {
      List<Scenarios.Result> results = Scenarios.read(file).runParts(weaveFile, name -> registries(name, new InMemoryBroker()));
      for (Scenarios.Result result : results) {
        System.out.println(result.failure() == null ? "ok      " + result.scenario()
            : "FAILED  " + result.scenario() + ": " + result.failure());
      }
      return results.stream().allMatch(result -> result.failure() == null);
    } catch (IllegalArgumentException | IOException e) {
      System.err.println(e.getMessage());
      return false;
    }
  }

  /**
   * Every aspect. An application adds its own code to it.
   *
   * @param database the name of a database in memory, or the JDBC address of one that lasts
   */
  public static Registry registry(String database, Broker broker) {
    return registry(Database.named(database), broker);
  }

  private static Registry registry(Database database, Broker broker) {
    return part(database, broker).with(UiPages.aspect());
  }

  /** The same without pages, for an application that is a part of another one: the pages of the whole show it too. */
  public static Registry part(String database, Broker broker) {
    return part(Database.named(database), broker);
  }

  private static Registry part(Database database, Broker broker) {
    return part("", database, broker, tables -> {}, System.out::println);
  }

  private static Registry part(String part, Database database, Broker broker, Consumer<OwnTables> opened, Consumer<String> says) {
    AtomicReference<Post> post = new AtomicReference<>();
    Aspect data = database.aspect(says, opened, postbox -> {
      post.set(new Post(postbox, broker, says));
      return post.get()::stop;
    });
    Aspect messages = post.get() == null ? MessageDelegate.aspect(broker) : MessageDelegate.aspect(part, post.get());
    return new Registry(
        RestDelegate.aspect(), messages, CrudDelegate.aspect(), ApprovalDelegate.aspect(), data, new DeclaredDocuments().aspect());
  }
}
