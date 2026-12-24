package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.Browser.quoted;
import static cloud.debraighter.hexagon.examples.Browser.until;

import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.examples.Browser.Tab;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Scenarios.Step;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Scenarios on the page of an application. Every person has a browser, with a tab for each item that this
 * person works on, so the tab shows what they have seen last.
 */
final class PageVisit implements Scenarios.Way {
  private static final ObjectMapper JSON = new ObjectMapper();
  /** What a page says to a person. */
  private static final String REASONS = "[...document.querySelectorAll(PART + ' [role=alert]')].map(one => one.textContent).join('')";

  /** Because of the person, the item or its state. Every other reason is shown to whoever tries. */
  private static final Set<Integer> LEFT_OUT = Set.of(401, 403, 404, 409);

  private final Browser browser;
  private InventedPersons persons;

  PageVisit(Browser browser) {
    this.browser = browser;
  }

  @Override
  public SignIn signIn(InventedPersons persons) {
    this.persons = persons;
    return persons;
  }

  @Override
  public String run(Weaver.Application application, List<Step> steps) throws IOException {
    Visit visit;
    try (Server server = new Server(0, application)) {
      visit = new Visit(application, "http://localhost:" + server.uri().getPort());
      try {
        for (Step step : steps) {
          try {
            visit.play(step);
          } catch (AssertionError e) {
            return step + ": " + e.getMessage();
          }
        }
        return null;
      } finally {
        visit.people.values().forEach(Browser.Person::leave);
      }
    }
  }

  private static void expect(boolean truth, String otherwise) {
    if (!truth) throw new AssertionError(otherwise);
  }

  private final class Visit {
    private final Weaver.Application application;
    private final String address;
    private final Map<String, Browser.Person> people = new HashMap<>();
    /** By person and item. */
    private final Map<List<String>, Tab> tabs = new HashMap<>();
    private final Map<String, String> ids = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    /** What was entered for a new item, because a page shows an item by one of its properties. */
    private final Map<String, JsonNode> entered = new HashMap<>();
    private JsonNode view;

    Visit(Weaver.Application application, String address) {
      this.application = application;
      this.address = address;
    }

    private void play(Step step) {
      Operation<?, ?> operation = step.operation();
      if (operation == Operation.CREATE) create(step);
      else if (operation == Operation.LIST) list(step);
      else if (operation == Operation.READ) read(step);
      else if (operation == Operation.UPDATE) update(step);
      else if (operation == Operation.DELETE) press(step, "Delete", "Deleted");
      else press(step, label(step), label(step) + ": done");
    }

    // Where a person is.

    private Browser.Person person(String name) {
      return people.computeIfAbsent(String.valueOf(name), key -> {
        Browser.Person person = browser.new Person();
        if (name != null) {
          Tab tab = person.open(address + persons.start());
          Tab.Thing choice = until(() -> tab.find("body", "button", name), "nobody can sign in as " + name);
          choice.click();
          shown(tab);
        }
        return person;
      });
    }

    private Tab open(String as, String place) {
      Tab tab = person(as).open(address + "/ui/#" + place);
      shown(tab);
      if (view == null) view = tab.value("fetch('app.json').then(answer => answer.json())");
      return tab;
    }

    /** The page gives the document its title when everything is there. */
    private static void shown(Tab tab) {
      until(() -> {
        JsonNode title = tab.value("location.pathname === '/ui/' ? document.title : null");
        return title != null && title.asText().contains(" · ") ? title : null;
      }, "the page is not shown");
    }

    private Tab item(Step step) {
      return tabs.computeIfAbsent(Arrays.asList(step.as(), step.item()),
          key -> open(step.as(), step.at() + "/" + ids.get(step.item())));
    }

    /** A button of an item. Whoever misses it loads the page again, because others may have changed the item. */
    private Tab.Thing button(Step step, String label) {
      Tab.Thing seen = item(step).find("main", "button", label);
      if (seen != null) return seen;
      tabs.remove(Arrays.asList(step.as(), step.item())).close();
      return item(step).find("main", "button", label);
    }

    // What the page knows of the contract.

    private JsonNode page(String path) {
      for (JsonNode page : view.get("pages")) if (page.get("path").asText().equals(path)) return page;
      throw new AssertionError("there is no page for " + path);
    }

    private static JsonNode named(JsonNode list, String name) {
      for (JsonNode one : list) if (one.get("name").asText().equals(name)) return one;
      throw new AssertionError("the page does not know " + name);
    }

    private String label(Step step) {
      item(step);
      return named(page(step.at()).get("actions"), step.operation().segment()).get("label").asText();
    }

    // What a person does.

    private void create(Step step) {
      Tab tab = open(step.as(), step.at());
      Tab.Thing start = tab.find("main", "link", "New");
      if (isAboutPerson(step)) {
        expect(start == null, "the page offers to create one");
        agreeOnReason(step, tab);
        return;
      }
      expect(start != null, "the page does not offer to create one" + reasons(tab, "main"));
      start.click();
      until(() -> tab.find("main", "button", "Save"), "there is no form");
      if (!fill(tab, "main", page(step.at()).get("fields"), step)) return;
      send(tab, tab.find("main", "button", "Save"));
      if (refused(tab, "main", step, page(step.at()).get("fields"))) return;
      done(tab, "main", "Saved");
      String id = until(() -> {
        JsonNode found = tab.value("location.hash.endsWith('/+') ? null : decodeURIComponent(location.hash.split('/').pop())");
        return found == null ? null : found.asText();
      }, "the page does not show the new item");
      if (step.then() != null) compare(tab, step);
      if (step.name() == null) return;
      ids.put(step.name(), id);
      names.put(id, step.name());
      entered.put(step.name(), step.with());
      tabs.put(Arrays.asList(step.as(), step.name()), tab);
    }

    private void read(Step step) {
      Tab tab = open(step.as(), step.at() + "/" + ids.get(step.item()));
      if (step.refused() != 0) {
        expect(!reasons(tab, "main").isEmpty(), "the page shows the item");
        agreeOnReason(step, tab);
        return;
      }
      expect(reasons(tab, "main").isEmpty(), "the page does not show it" + reasons(tab, "main"));
      tabs.put(Arrays.asList(step.as(), step.item()), tab);
      if (step.then() != null) compare(tab, step);
    }

    private void update(Step step) {
      Tab.Thing save = button(step, "Save");
      Tab tab = item(step);
      if (isAboutPerson(step)) {
        expect(save == null, "the page offers to change it");
      }
      if (save == null && step.refused() != 0) {
        agreeOnReason(step, tab);
        return;
      }
      expect(save != null, "the page does not offer to change it" + reasons(tab, "main"));
      if (!fill(tab, "main", page(step.at()).get("fields"), step)) return;
      send(tab, save);
      if (refused(tab, "main", step, page(step.at()).get("fields"))) {
        agreeOnItem(step, tab);
        return;
      }
      done(tab, "main", "Saved");
      if (step.then() != null) compare(tab, step);
    }

    /** An action or a deletion: a button, and sometimes a question before it happens. */
    private void press(Step step, String label, String said) {
      Tab.Thing button = button(step, label);
      Tab tab = item(step);
      if (isAboutPerson(step)) {
        expect(button == null, "the page offers " + label);
      }
      if (button == null && step.refused() != 0) {
        agreeOnReason(step, tab);
        return;
      }
      expect(button != null, "the page does not offer " + label + reasons(tab, "main"));
      JsonNode fields = step.operation() == Operation.DELETE ? JSON.createArrayNode()
          : named(page(step.at()).get("actions"), step.operation().segment()).get("fields");
      send(tab, button);
      String part = fields == null ? "main" : "dialog";
      if (fields != null) {
        until(() -> tab.find("dialog", "button", label), "there is no question");
        if (!fill(tab, "dialog", fields, step)) return;
        send(tab, tab.find("dialog", "button", label));
      }
      if (refused(tab, part, step, fields)) {
        agreeOnItem(step, tab);
        if (step.refused() == 409) {
          Tab now = open(step.as(), step.at() + "/" + ids.get(step.item()));
          expect(now.find("main", "button", label) == null, "the page offers " + label + " in a state that does not allow it");
          agreeOnReason(step, now);
        }
        return;
      }
      done(tab, part, said);
      if (step.then() != null) compare(tab, step);
    }

    private void list(Step step) {
      Tab tab = open(step.as(), step.at());
      if (step.refused() != 0) {
        // Without the list the page asks for an id, or says why there is nothing.
        expect(!reasons(tab, "main").isEmpty() || tab.find("main", "button", "Open") != null, "the page shows a list");
        agreeOnReason(step, tab);
        return;
      }
      if (!step.with().isEmpty()) {
        expect(fill(tab, "form.search", page(step.at()).get("search"), step), "the page cannot search like this");
        tab.value("document.title = ''");
        tab.find("form.search", "button", "Search").click();
        shown(tab);
      }
      if (step.then() == null) {
        expect(reasons(tab, "main").isEmpty(), "the page shows no list" + reasons(tab, "main"));
        return;
      }
      List<String> expected = new ArrayList<>();
      step.then().forEach(name -> expected.add(name.asText()));
      List<String> found = new ArrayList<>();
      while (true) {
        expect(reasons(tab, "main").isEmpty(), "the page shows no list" + reasons(tab, "main"));
        for (JsonNode id : tab.value("[...document.querySelectorAll('tbody tr')].map(row => "
            + "decodeURIComponent((row.querySelector('a')?.hash ?? '').split('/').pop()))")) {
          found.add(names.getOrDefault(id.asText(), "an item without a name"));
        }
        Tab.Thing next = tab.find("main", "link", "Next");
        if (next == null) break;
        tab.value("document.title = ''");
        next.click();
        shown(tab);
      }
      if (!step.with().has("sort")) {
        expected.sort(null);
        found.sort(null);
      }
      expect(expected.equals(found), "must list " + expected + ", and lists " + found);
    }

    /** @return whether everything could be entered. What a page does not even offer to choose is refused by the page itself */
    private boolean fill(Tab tab, String part, JsonNode fields, Step step) {
      List<String> notOffered = new ArrayList<>();
      for (var input : step.with().properties()) {
        JsonNode field = named(fields, input.getKey());
        JsonNode value = input.getValue().isObject()
            ? JSON.getNodeFactory().textNode(ids.get(input.getValue().get("item").asText())) : input.getValue();
        Tab.Thing control = control(tab, part, field);
        expect(control != null, "there is no field " + field.get("label").asText());
        String kind = control.with("function () { return this.tagName === 'SELECT' ? 'select' : this.type; }").asText();
        if (kind.equals("select")) {
          boolean chosen = control.with("function (value) { this.value = value; this.dispatchEvent(new Event('change')); return this.value === value; }",
              value.isNull() ? "" : value.toString()).asBoolean();
          if (!chosen) {
            expect(step.refused() == 400, "the page does not offer " + value + " for " + field.get("label").asText());
            notOffered.add(input.getKey());
          }
        } else if (kind.equals("checkbox")) {
          if (control.with("function () { return this.checked; }").asBoolean() != value.asBoolean()) control.click();
        } else {
          control.type(value.isNull() ? "" : value.isNumber() ? value.decimalValue().toPlainString() : value.asText());
        }
      }
      // If the step is about another field, that one has to say so.
      return notOffered.isEmpty() || step.property() != null && !notOffered.contains(step.property());
    }

    private static Tab.Thing control(Tab tab, String part, JsonNode field) {
      for (String name : List.of(field.get("label").asText(), field.get("label").asText() + " (optional)")) {
        for (String role : List.of("textbox", "spinbutton", "combobox", "checkbox")) {
          Tab.Thing found = tab.find(part, role, name);
          if (found != null) return found;
        }
      }
      return null;
    }

    // What the page answers.

    private static boolean isAboutPerson(Step step) {
      return step.refused() == 401 || step.refused() == 403;
    }

    /** The page only leaves out what the service refuses. So the service has to say why, for the item as it is now. */
    private void agreeOnReason(Step step, Tab tab) {
      expect(LEFT_OUT.contains(step.refused()), "the page does not offer it");
      int status = answer(step, tab);
      expect(status == step.refused(), "the page does not offer it, and the service answers " + status);
    }

    /** What the service answers to this step of this person, who has just looked at the item. */
    private int answer(Step step, Tab tab) {
      Operation<?, ?> operation = step.operation();
      String path = step.at() + (step.item() == null ? "" : "/" + ids.get(step.item())) + (operation.action ? "/" + operation.segment() : "");
      Resource resource = application.resources().get(step.at()).resource();
      ObjectNode input = JSON.createObjectNode();
      ArrayNode without = JSON.createArrayNode();
      step.with().properties().forEach(one -> {
        if (one.getValue().isNull()) without.add(one.getKey());
        else input.set(one.getKey(), one.getValue().isObject()
            ? JSON.getNodeFactory().textNode(ids.get(one.getValue().get("item").asText())) : one.getValue());
      });
      Resource.Input asked = operation.action ? resource.actions().get(operation.segment()).input() : null;
      boolean sends = operation == Operation.CREATE || operation == Operation.UPDATE
          || asked != null && (asked.required() || !step.with().isEmpty());
      if (operation == Operation.UPDATE) resource.properties().keySet().stream().filter(resource::readOnly).forEach(without::add);
      return tab.value("(async () => {"
          + " const headers = {};"
          + " let body = " + (sends ? input : "undefined") + ";"
          + (step.item() == null ? "" : " const now = await fetch(" + quoted(step.at() + "/" + ids.get(step.item())) + ");"
              + " if (now.status === 404) return 404;"
              + " if (now.headers.has('etag')) headers['If-Match'] = now.headers.get('etag');"
              + (operation == Operation.UPDATE ? " if (now.ok) body = { ...await now.json(), ...body };"
                  + " for (const name of " + without + ") delete body[name];" : ""))
          + " if (body) { headers['Content-Type'] = 'application/json'; body = JSON.stringify(body); }"
          + " return (await fetch(" + quoted(path) + ", { method: " + quoted(operation.method.toUpperCase()) + ", headers, body })).status;"
          + " })()").asInt();
    }

    /** What the service answers to this person who asks for the item. */
    private int status(Step step, Tab tab) {
      return tab.value("fetch(" + quoted(step.at() + "/" + ids.get(step.item())) + ").then(answer => answer.status)").asInt();
    }

    /** A page that was open before shows any reason in the same way, so whether the item is gone needs a question of its own. */
    private void agreeOnItem(Step step, Tab tab) {
      boolean gone = status(step, tab) == 404;
      expect(gone == (step.refused() == 404), gone ? "the item is gone" : "the item is still there");
    }

    private static String reasons(Tab tab, String part) {
      JsonNode reasons = tab.value(REASONS.replace("PART", quoted(part)));
      return reasons == null || reasons.asText().isEmpty() ? "" : ": " + reasons.asText();
    }

    private static String atFields(Tab tab, String part) {
      return tab.value("[...document.querySelectorAll(" + quoted(part) + " + ' .field .problem')].map(one => one.textContent).join('')").asText();
    }

    private static boolean refused(Tab tab, String part, Step step, JsonNode fields) {
      if (step.refused() == 0) return false;
      if (step.property() != null) {
        JsonNode field = named(fields, step.property());
        until(() -> {
          Tab.Thing control = control(tab, part, field);
          return control != null && control.with("function () { return this.getAttribute('aria-invalid') === 'true' && this.getAttribute('aria-describedby')"
              + ".split(' ').some(id => id.endsWith('-problem') && document.getElementById(id).textContent !== ''); }").asBoolean() ? control : null;
        }, "the page shows no reason at " + field.get("label").asText());
      } else {
        until(() -> reasons(tab, part).isEmpty() && atFields(tab, part).isEmpty() ? null : true, "the page shows no reason");
        expect(step.refused() != 412 || reasons(tab, part).contains("Load the latest state"), "the page does not offer the latest state");
      }
      return true;
    }

    /** The page draws everything again when something has changed, so this mark is gone then. */
    private static void send(Tab tab, Tab.Thing button) {
      tab.value("void document.querySelector('main h1').setAttribute('data-before', '')");
      button.click();
    }

    private static void done(Tab tab, String part, String said) {
      until(() -> {
        JsonNode answered = tab.value("document.querySelector('[role=status]').textContent === " + quoted(said)
            + " && !document.querySelector('[data-before], dialog')");
        if (answered != null && answered.asBoolean()) return true;
        String reasons = reasons(tab, part);
        expect(reasons.isEmpty(), "refused" + reasons);
        return null;
      }, "the page does not say '" + said + "'");
    }

    private void compare(Tab tab, Step step) {
      for (var expected : step.then().properties()) {
        JsonNode field = named(page(step.at()).get("fields"), expected.getKey());
        String shown = text(tab, field);
        expect(shown != null && same(expected.getValue(), shown, field),
            field.get("label").asText() + " must be " + expected.getValue() + ", and the page shows '" + shown + "'");
      }
    }

    /** What stands in the field, or beside the label. */
    private static String text(Tab tab, JsonNode field) {
      Tab.Thing control = control(tab, "main", field);
      if (control != null) {
        return control.with("function () { return this.type === 'checkbox' ? String(this.checked) : this.tagName === 'SELECT' && this.value"
            + " ? String(JSON.parse(this.value)) : this.value; }").asText();
      }
      JsonNode found = tab.value("[...document.querySelectorAll('dt')].find(one => one.textContent === "
          + quoted(field.get("label").asText()) + ")?.nextElementSibling.textContent ?? null");
      return found == null ? null : found.asText();
    }

    private boolean same(JsonNode expected, String shown, JsonNode field) {
      if (expected.isNull()) return shown.isEmpty() || shown.equals("–");
      if (expected.isObject()) {
        String item = expected.get("item").asText();
        return shown.equals(ids.get(item)) || field.has("show") && shown.equals(entered.get(item).path(field.get("show").asText()).asText());
      }
      if (expected.isBoolean()) return List.of(expected.asText(), expected.asBoolean() ? "Yes" : "No").contains(shown);
      try {
        return expected.isNumber() ? new BigDecimal(shown).compareTo(expected.decimalValue()) == 0 : shown.equals(expected.asText());
      } catch (NumberFormatException e) {
        return false;
      }
    }
  }
}
