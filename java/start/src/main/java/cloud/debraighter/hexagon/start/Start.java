package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.messages.MessageDelegate;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import cloud.debraighter.hexagon.ui.UiPages;
import java.io.IOException;
import java.nio.file.Path;
import org.h2.jdbcx.JdbcDataSource;

/**
 * Starts any weave file. An application without special cases has no code of its own: its
 * contracts and its weave file are all there is.
 */
public final class Start {
  private Start() {}

  /** Usage: Start weave.yaml [port], or Start --check weave.yaml */
  public static void main(String[] args) throws IOException {
    boolean checkOnly = args.length > 0 && args[0].equals("--check");
    if (args.length < (checkOnly ? 2 : 1)) {
      System.err.println("Usage: Start weave.yaml [port], or Start --check weave.yaml");
      return;
    }
    if (checkOnly) {
      System.exit(check(Path.of(args[1])) ? 0 : 1);
    }
    int port = args.length > 1 ? Integer.parseInt(args[1]) : 8080;
    System.out.println("Listening on " + start(Path.of(args[0]), port, "application", new InMemoryBroker()).uri());
  }

  public static Server start(Path weaveFile, int port, String database, Broker broker) throws IOException {
    return new Server(port, Weaver.application(weaveFile, registry(database, broker)));
  }

  /** Says what is wrong with a weave file and its contracts. Opens no port and no database. */
  static boolean check(Path weaveFile) {
    try {
      Weaver.check(weaveFile, registry("check", new InMemoryBroker()));
      System.out.println(weaveFile + ": no mistakes found");
      return true;
    } catch (IllegalArgumentException | IOException e) {
      System.err.println(e.getMessage());
      return false;
    }
  }

  /** Every aspect, with a database in memory. An application adds its own code to it. */
  public static Registry registry(String database, Broker broker) {
    JdbcDataSource dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:" + database + ";DB_CLOSE_DELAY=-1");
    return new Registry(
        RestDelegate.aspect(), MessageDelegate.aspect(broker), CrudDelegate.aspect(), ApprovalDelegate.aspect(),
        SqlStoreDelegate.aspect(dataSource), UiPages.aspect());
  }
}
