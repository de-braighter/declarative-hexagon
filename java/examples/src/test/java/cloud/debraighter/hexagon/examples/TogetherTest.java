package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.conventional.desk.DeskApplication;
import cloud.debraighter.conventional.library.LibraryApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Start;
import cloud.debraighter.hexagon.library.Library;
import java.nio.file.Path;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The library and the desk on one broker. Each of the two exists declared and written the usual
 * way, and every pairing has to play the same game, because the contracts are the same.
 */
class TogetherTest {
  @ParameterizedTest(name = "library {0}, desk {1}")
  @CsvSource({"declared,declared", "usual,usual", "declared,usual", "usual,declared"})
  void aLoanTravelsToTheDeskAndBack(String libraryBuild, String deskBuild) throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    String name = libraryBuild + "-" + deskBuild;
    Http library;
    Http desk;
    AutoCloseable first;
    AutoCloseable second;
    if (libraryBuild.equals("declared")) {
      var server = Library.start(0, Path.of("../../example/library/weave.yaml"), "library-" + name, broker);
      library = new Http(server.uri());
      first = server;
    } else {
      var application = new LibraryApplication(0, "library-" + name, broker);
      library = new Http(application.uri());
      first = application;
    }
    if (deskBuild.equals("declared")) {
      var server = Start.start(Path.of("../../example/desk/weave.yaml"), 0, "desk-" + name, broker);
      desk = new Http(server.uri());
      second = server;
    } else {
      var application = new DeskApplication(0, "desk-" + name, broker);
      desk = new Http(application.uri());
      second = application;
    }
    try (first; second) {
      String id = library.send("POST", "/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}")
          .body().path("id").asText();
      assertEquals(404, desk.send("GET", "/pickups/" + id, "").status());

      library.send("POST", "/loans/" + id + "/approve", "");
      assertEquals("waiting", desk.send("GET", "/pickups/" + id, "").body().path("status").asText());

      desk.send("POST", "/pickups/" + id + "/collect", "");
      assertEquals("active", library.send("GET", "/loans/" + id, "").body().path("status").asText());

      desk.send("POST", "/pickups/" + id + "/return", "");
      assertEquals("returned", library.send("GET", "/loans/" + id, "").body().path("status").asText());
      assertEquals(1, broker.published("loan.returned").size());
    }
  }
}
