package cloud.debraighter.conventional.masterdata.warehouse;

import cloud.debraighter.hexagon.messages.Broker;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.Executors;
import org.h2.jdbcx.JdbcDataSource;

/** The warehouse, written the usual way. It keeps a copy of the products of the catalog. */
public final class WarehouseApplication implements AutoCloseable {
  private final HttpServer server;

  public WarehouseApplication(int port, String database, Broker broker) throws IOException {
    JdbcDataSource dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:" + database + ";DB_CLOSE_DELAY=-1");

    ProductRepository repository = new ProductRepository(dataSource);
    new ProductEvents(broker, repository);
    ProductController products = new ProductController(repository);

    server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
    server.createContext("/products", products::handle);
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.start();
  }

  public URI uri() {
    return URI.create("http://localhost:" + server.getAddress().getPort());
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
