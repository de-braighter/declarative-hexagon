package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Two applications in one, under one sign-in: a person signs in once, and each part gives them what its own contract
 * says. The second part is the expenses with the roles of staff and lead exchanged.
 */
abstract class SharedSignInSuite {
  static final Path PERSONS = ExpensesSuite.EXPENSES.resolve("persons.yaml");
  private static final String EXPENSE = "{\"title\":\"Train\",\"amount\":12.5}";

  @TempDir Path directory;

  /** An application that runs, and where its invented persons begin, such as /sign-in?key=… */
  interface Running extends AutoCloseable {
    URI uri();

    String signIn();
  }

  /** Starts the build with the persons of the file {@link #PERSONS}. */
  abstract Running start(Path weave) throws Exception;

  private Path weave() throws Exception {
    Path swapped = Files.createDirectory(directory.resolve("swapped"));
    Files.copy(ExpensesSuite.EXPENSES.resolve("weave.yaml"), swapped.resolve("weave.yaml"));
    Files.writeString(swapped.resolve("openapi.yaml"), Files.readString(ExpensesSuite.EXPENSES.resolve("openapi.yaml"))
        .replace("STAFF", "OTHER").replace("LEAD", "STAFF").replace("OTHER", "LEAD"));
    return Files.writeString(directory.resolve("weave.yaml"), """
        parts:
          plain: { use: %s, at: /plain }
          swapped: { use: swapped/weave.yaml, at: /swapped }
        """.formatted(ExpensesSuite.EXPENSES.toAbsolutePath().normalize().resolve("weave.yaml")));
  }

  @Test
  void onePersonHasInEachPartTheRolesOfItsContract() throws Exception {
    try (Running running = start(weave())) {
      Http http = new Http(running.uri());
      String[] sam = signedIn(http, running, "Sam");
      String[] lea = signedIn(http, running, "Lea");
      for (var expected : Map.of("/plain/expenses", List.of(201, 403), "/swapped/expenses", List.of(403, 201)).entrySet()) {
        String path = expected.getKey();
        assertEquals(401, http.send("POST", path, EXPENSE).status(), path);
        assertEquals(expected.getValue().get(0), http.send("POST", path, EXPENSE, sam).status(), "Sam at " + path);
        assertEquals(expected.getValue().get(1), http.send("POST", path, EXPENSE, lea).status(), "Lea at " + path);
        assertEquals(1, http.send("GET", path, "", lea).body().size(), "each part keeps its own expenses");
      }
      var may = http.send("GET", "/ui/person.json", "", sam).body().path("may");
      assertEquals(4, may.size());
      assertEquals("[\"list\",\"create\",\"read\",\"update\",\"delete\"]", may.path("/plain/expenses").path("operations").toString());
      assertEquals("[\"approve\"]", may.path("/swapped/expenses").path("actions").toString());
    }
  }

  /** The sign-in stands beside the whole application and not in a part. */
  @Test
  void thereIsOneWayIn() throws Exception {
    try (Running running = start(weave())) {
      Http http = new Http(running.uri());
      assertEquals(404, http.send("GET", "/plain/sign-in", "").status());
      assertEquals(404, http.send("GET", "/plain/ui/", "").status());
    }
  }

  private static String[] signedIn(Http http, Running running, String person) throws Exception {
    var in = http.page("POST", running.signIn() + "&person=" + person, "Sec-Fetch-Site", "same-origin");
    String cookie = in.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    return new String[] {"Cookie", cookie, "Sec-Fetch-Site", "same-origin"};
  }
}
