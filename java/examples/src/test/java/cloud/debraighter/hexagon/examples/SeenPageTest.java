package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** The page shows a person only the fields that this person sees, and a change by one person keeps what only another one sees. */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class SeenPageTest {
  private static final Path FIXTURE = Path.of("../../conformance/http/fixtures/seen");

  private static Browser.Tab.Thing thing(Browser.Tab tab, String name, String role) {
    tab.settle();
    Browser.Tab.Thing found = tab.page().find(name, role);
    assertNotNull(found, () -> "there is no " + role + " '" + name + "' in " + tab.page().text());
    return found;
  }

  private static String address(Server server) {
    return "http://localhost:" + server.uri().getPort();
  }

  private static Browser.Tab signedIn(Browser.Person person, Server server, InventedPersons persons, String name, String page) {
    Browser.Tab tab = person.open(address(server) + persons.start());
    thing(tab, name, "button").click();
    thing(tab, "Sign out", "button");
    return person.open(address(server) + "/ui/" + page);
  }

  @Test
  void aWorkerSeesNoPriceAndKeepsIt() throws IOException {
    InventedPersons persons = InventedPersons.read(FIXTURE.resolve("persons.yaml"));
    try (Browser browser = new Browser();
        Server server = Start.start(FIXTURE.resolve("weave.yaml"), 0, "seen-page", new InMemoryBroker(), persons)) {
      Browser.Person leo = browser.new Person();
      Browser.Tab lead = signedIn(leo, server, persons, "Leo", "#/jobs/+");
      thing(lead, "Title", "textbox").type("roof");
      thing(lead, "Hours", "spinbutton").type("5");
      thing(lead, "Price (optional)", "spinbutton").type("4711");
      thing(lead, "Save", "button").click();
      thing(lead, "Back to the list", "link").click();
      Browser.until(() -> lead.page().text().contains("4711") ? true : null, "the lead sees no price");

      Browser.Person mia = browser.new Person();
      Browser.Tab worker = signedIn(mia, server, persons, "Mia", "#/jobs");
      thing(worker, "roof", "cell");
      assertNull(worker.page().find("Price", "columnheader"));
      assertFalse(worker.page().text().contains("4711"));
      thing(worker, "Leo", "link").click();
      thing(worker, "Hours", "spinbutton").type("6");
      assertNull(worker.page().find("Price (optional)", "spinbutton"));
      thing(worker, "Save", "button").click();
      Browser.until(() -> worker.page().text().contains("Saved") ? true : null, "nothing is saved");
      thing(worker, "Back to the list", "link").click();
      thing(worker, "6", "cell");

      Browser.Tab later = leo.open(address(server) + "/ui/#/jobs");
      thing(later, "6", "cell");
      assertTrue(later.page().text().contains("4711"), "the price is gone");

      // Nobody tells this worker anything of a price, but its id still leads to it.
      Browser.Tab priced = leo.open(address(server) + "/ui/#/prices/+");
      thing(priced, "Text (optional)", "textbox").type("nail");
      thing(priced, "Save", "button").click();
      Browser.until(() -> priced.page().text().contains("Saved") ? true : null, "nothing is saved");
      Browser.Tab empty = mia.open(address(server) + "/ui/#/prices");
      thing(empty, "Id", "columnheader");
      assertFalse(empty.page().text().contains("nail"));
      assertTrue(empty.page().all("link").size() > 3, "no link leads to the price");
      mia.leave();
      leo.leave();
    }
  }
}
