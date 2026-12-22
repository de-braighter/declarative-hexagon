package cloud.debraighter.conventional.masterdata.catalog;

import cloud.debraighter.hexagon.messages.Broker;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.Executors;
import org.h2.jdbcx.JdbcDataSource;

/** The catalog, written the usual way. It owns the products and tells the other systems. */
public final class CatalogApplication implements AutoCloseable {
  private final HttpServer server;

  public CatalogApplication(int port, String database, Broker broker) throws IOException {
    JdbcDataSource dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:" + database + ";DB_CLOSE_DELAY=-1");

    ProductService service = new ProductService(new ProductRepository(dataSource), new ProductEvents(broker));
    ProductController products = new ProductController(service);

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
