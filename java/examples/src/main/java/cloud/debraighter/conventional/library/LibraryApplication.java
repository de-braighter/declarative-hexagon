package cloud.debraighter.conventional.library;

import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.Executors;
import org.h2.jdbcx.JdbcDataSource;

/**
 * The same library, written the usual way: a controller, a service and a repository for each
 * resource. It keeps the same contracts as the declared one and passes the same tests.
 */
public final class LibraryApplication implements AutoCloseable {
  private final HttpServer server;

  public LibraryApplication(int port, String database, Broker broker) throws IOException {
    JdbcDataSource dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:" + database + ";DB_CLOSE_DELAY=-1");

    BookController books = new BookController(new BookService(new BookRepository(dataSource)));
    MemberController members = new MemberController(new MemberService(new MemberRepository(dataSource)));
    LoanEvents events = new LoanEvents(broker);
    LoanService loanService = new LoanService(new LoanRepository(dataSource), events);
    events.listen(loanService);
    LoanController loans = new LoanController(loanService);

    server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
    server.createContext("/books", books::handle);
    server.createContext("/members", members::handle);
    server.createContext("/loans", loans::handle);
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.start();
  }

  public static void main(String[] args) throws IOException {
    System.out.println("Listening on " + new LibraryApplication(8080, "library", new InMemoryBroker()).uri());
  }

  public URI uri() {
    return URI.create("http://localhost:" + server.getAddress().getPort());
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
