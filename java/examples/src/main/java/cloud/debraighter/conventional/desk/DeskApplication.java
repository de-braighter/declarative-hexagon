package cloud.debraighter.conventional.desk;

import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.Executors;
import org.h2.jdbcx.JdbcDataSource;

/** The desk, written the usual way. It is the other end of the library. */
public final class DeskApplication implements AutoCloseable {
  private final HttpServer server;

  public DeskApplication(int port, String database, Broker broker) throws IOException {
    JdbcDataSource dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:" + database + ";DB_CLOSE_DELAY=-1");

    PickupEvents events = new PickupEvents(broker);
    PickupService service = new PickupService(new PickupRepository(dataSource), events);
    events.listen(service);
    PickupController pickups = new PickupController(service);

    server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
    server.createContext("/pickups", pickups::handle);
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.start();
  }

  public static void main(String[] args) throws IOException {
    System.out.println("Listening on " + new DeskApplication(8081, "desk", new InMemoryBroker()).uri());
  }

  public URI uri() {
    return URI.create("http://localhost:" + server.getAddress().getPort());
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
