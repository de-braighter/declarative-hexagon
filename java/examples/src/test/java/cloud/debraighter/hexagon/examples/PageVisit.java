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
import java.util.regex.Pattern;

/**
 * Scenarios on the page of an application, whichever page draws it. It finds everything by role, name and
 * description, as somebody does who does not see the page, and a link does the same as a button. It also
 * knows the addresses of a page. Every person has a browser, with a tab for each item that this person
 * works on, so the tab shows what they have seen last.
 */
final class PageVisit implements Scenarios.Way {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String[] PRESSED = {"button", "link"};
  private static final String[] FIELDS = {"textbox", "spinbutton", "combobox", "checkbox", "Date"};

  /** Because of the person, the item or its state. Every other reason is shown to whoever tries. */
  private static final Set<Integer> LEFT_OUT = Set.of(401, 403, 404, 409);

  /** Where a visit takes place: the address of a running application, and where its invented persons begin. */
  record Hosted(String address, String start, AutoCloseable server) {}

  /** Starts a build that serves an application that nobody has used yet. */
  interface Host {
    Hosted open(Weaver.Application application, InventedPersons persons) throws IOException;
  }

  private final Browser browser;
  private final Host host;
  private InventedPersons persons;

  /** Visits the Java build. */
  PageVisit(Browser browser) {
    this(browser, PageVisit::java);
  }

  /** @param host the build that serves the page, such as the Node.js build */
  PageVisit(Browser browser, Host host) {
    this.browser = browser;
    this.host = host;
  }

  private static Hosted java(Weaver.Application application, InventedPersons persons) throws IOException {
    Server server = new Server(0, application);
    return new Hosted("http://localhost:" + server.uri().getPort(), persons == null ? null : persons.start(), server);
  }

  @Override
  public SignIn signIn(InventedPersons persons) {
    this.persons = persons;
    return persons;
  }

  @Override
  public String run(Weaver.Application application, List<Step> steps) throws IOException {
    Hosted hosted = host.open(application, persons);
    try (AutoCloseable server = hosted.server()) {
      Visit visit = new Visit(application, hosted.address(), hosted.start());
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
    } catch (IOException | RuntimeException failure) {
      throw failure;
    } catch (Exception failure) {
      throw new IOException("The application did not stop", failure);
    }
  }

  private static void expect(boolean truth, String otherwise) {
    if (!truth) throw new AssertionError(otherwise);
  }

  private final class Visit {
    private final Weaver.Application application;
    private final String address;
    /** Where invented persons begin, or null where nobody signs in. */
    private final String start;
    private final Map<String, Browser.Person> people = new HashMap<>();
    /** By person and item. */
    private final Map<List<String>, Tab> tabs = new HashMap<>();
    private final Map<String, String> ids = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    /** What was entered for a new item, because a page shows an item by one of its properties. */
    private final Map<String, JsonNode> entered = new HashMap<>();
    private JsonNode view;

    Visit(Weaver.Application application, String address, String start) {
      this.application = application;
      this.address = address;
      this.start = start;
    }

    private void play(Step step) {
      // The page's own words come with the view, which the first open page reads.
      if (view == null) open(step.as(), step.at()).close();
      Operation<?, ?> operation = step.operation();
      if (operation == Operation.CREATE) create(step);
      else if (operation == Operation.LIST) list(step);
      else if (operation == Operation.READ) read(step);
      else if (operation == Operation.UPDATE) update(step);
      else if (operation == Operation.DELETE) press(step, word("Delete"), word("Deleted"));
      else press(step, label(step), word("{action}: done", "action", label(step)));
    }

    // Where a person is.

    private Browser.Person person(String name) {
      return people.computeIfAbsent(String.valueOf(name), key -> {
        Browser.Person person = browser.new Person();
        if (name != null) {
          Tab tab = person.open(address + start);
          Tab.Thing choice = until(() -> tab.page().find(name, PRESSED), "nobody can sign in as " + name);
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

    private static void shown(Tab tab) {
      tab.settle();
      until(() -> {
        JsonNode title = tab.value("location.pathname === '/ui/' ? document.title : null");
        return title != null && title.asText().contains(" · ") ? title : null;
      }, "the page is not shown");
    }

    /** The part of the page that a person looks at: a question that has to be answered first, or the page itself. */
    private static Tab.Thing part(Tab tab) {
      List<Tab.Thing> questions = tab.page().all("dialog");
      return questions.isEmpty() ? until(() -> tab.page().all("main").stream().findFirst().orElse(null), "the page has no main part") : questions.getFirst();
    }

    private static boolean asks(Tab tab) {
      return !tab.page().all("dialog").isEmpty();
    }

    private Tab item(Step step) {
      return tabs.computeIfAbsent(Arrays.asList(step.as(), step.item()),
          key -> open(step.as(), step.at() + "/" + ids.get(step.item())));
    }

    /** A button of an item. Whoever misses it loads the page again, because others may have changed the item. */
    private Tab.Thing button(Step step, String label) {
      Tab.Thing seen = part(item(step)).find(label, PRESSED);
      if (seen != null) return seen;
      tabs.remove(Arrays.asList(step.as(), step.item())).close();
      return part(item(step)).find(label, PRESSED);
    }

    // What the page knows of the contract.

    /** A name inside a sentence, as the page writes it: in small letters in English, as it is in other languages. */
    private String inSentence(String name) {
      String language = view == null ? "en" : view.path("language").asText("en");
      return language.equals("en") || language.startsWith("en-") ? name.toLowerCase() : name;
    }

    /** The words of an entry of a list, whatever its number. */
    private Pattern entryWords(JsonNode field) {
      String number = "\u0000";
      String words = word("{entry} {number}", "entry", field.get("entry").asText(), "number", number);
      return Pattern.compile(Pattern.quote(words).replace(number, "\\E\\d+\\Q"));
    }

    /** The page's words for its English words, with each {name} replaced by the value that follows its name. */
    private String word(String english, Object... namesAndValues) {
      JsonNode own = view == null ? null : view.path("words").path(english);
      String text = own != null && own.isTextual() ? own.asText() : english;
      for (int at = 0; at + 1 < namesAndValues.length; at += 2) {
        text = text.replace("{" + namesAndValues[at] + "}", String.valueOf(namesAndValues[at + 1]));
      }
      return text;
    }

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
      Tab.Thing start = part(tab).find(word("New"), PRESSED);
      if (isAboutPerson(step)) {
        expect(start == null, "the page offers to create one");
        agreeOnReason(step, tab);
        return;
      }
      expect(start != null, "the page does not offer to create one" + reasons(tab));
      send(tab, start);
      until(() -> part(tab).find(word("Save"), PRESSED), "there is no form");
      if (!fill(tab, page(step.at()).get("fields"), step)) return;
      send(tab, part(tab).find(word("Save"), PRESSED));
      if (refused(tab, step, page(step.at()).get("fields"))) return;
      done(tab, word("Saved"));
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
        expect(!reasons(tab).isEmpty(), "the page shows the item");
        agreeOnReason(step, tab);
        return;
      }
      expect(reasons(tab).isEmpty(), "the page does not show it" + reasons(tab));
      tabs.put(Arrays.asList(step.as(), step.item()), tab);
      if (step.then() != null) compare(tab, step);
    }

    private void update(Step step) {
      Tab.Thing save = button(step, word("Save"));
      Tab tab = item(step);
      if (isAboutPerson(step)) {
        expect(save == null, "the page offers to change it");
      }
      if (save == null && step.refused() != 0) {
        agreeOnReason(step, tab);
        return;
      }
      expect(save != null, "the page does not offer to change it" + reasons(tab));
      if (!fill(tab, page(step.at()).get("fields"), step)) return;
      send(tab, part(tab).find(word("Save"), PRESSED));
      if (refused(tab, step, page(step.at()).get("fields"))) {
        agreeOnItem(step, tab);
        return;
      }
      done(tab, word("Saved"));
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
      expect(button != null, "the page does not offer " + label + reasons(tab));
      JsonNode fields = step.operation() == Operation.DELETE ? JSON.createArrayNode()
          : named(page(step.at()).get("actions"), step.operation().segment()).get("fields");
      send(tab, button);
      if (fields != null) {
        until(() -> asks(tab) ? part(tab).find(label, PRESSED) : null, "there is no question");
        if (!fill(tab, fields, step)) return;
        send(tab, part(tab).find(label, PRESSED));
      }
      if (refused(tab, step, fields)) {
        agreeOnItem(step, tab);
        if (step.refused() == 409) {
          Tab now = open(step.as(), step.at() + "/" + ids.get(step.item()));
          expect(part(now).find(label, PRESSED) == null, "the page offers " + label + " in a state that does not allow it");
          agreeOnReason(step, now);
        }
        return;
      }
      done(tab, said);
      if (step.then() != null) compare(tab, step);
    }

    private void list(Step step) {
      Tab tab = open(step.as(), step.at());
      if (step.refused() != 0) {
        // Without the list the page asks for an id, or says why there is nothing.
        expect(!reasons(tab).isEmpty() || part(tab).find(word("Open"), PRESSED) != null, "the page shows a list");
        agreeOnReason(step, tab);
        return;
      }
      if (!step.with().isEmpty()) {
        expect(fill(tab, page(step.at()).get("search"), step), "the page cannot search like this");
        send(tab, part(tab).find(word("Search"), PRESSED));
      }
      if (step.then() == null) {
        expect(reasons(tab).isEmpty(), "the page shows no list" + reasons(tab));
        return;
      }
      List<String> expected = new ArrayList<>();
      step.then().forEach(name -> expected.add(name.asText()));
      List<String> found = new ArrayList<>();
      while (true) {
        expect(reasons(tab).isEmpty(), "the page shows no list" + reasons(tab));
        int rows = rows(tab).size();
        for (int row = 0; row < rows; row++) found.add(itemOf(tab, row));
        Tab.Thing next = part(tab).find(word("Next"), PRESSED);
        if (next == null) break;
        send(tab, next);
      }
      if (!step.with().has("sort")) {
        expected.sort(null);
        found.sort(null);
      }
      expect(expected.equals(found), "must list " + expected + ", and lists " + found);
    }

    /** The rows of the list without its head. */
    private static List<Tab.Thing> rows(Tab tab) {
      return part(tab).all("row").stream().filter(row -> row.all("columnheader").isEmpty()).toList();
    }

    /** Which item a row stands for: a person opens it, and goes back. */
    private String itemOf(Tab tab, int row) {
      List<Tab.Thing> ways = rows(tab).get(row).all(PRESSED);
      if (ways.isEmpty()) return "an item that nobody can open";
      send(tab, ways.getFirst());
      String id = address(tab);
      tab.value("history.back()");
      shown(tab);
      return names.getOrDefault(id, "an item without a name");
    }

    /** The last part of the address: the id of an item. */
    private static String address(Tab tab) {
      return tab.value("decodeURIComponent(location.hash.split('/').pop())").asText();
    }

    /** @return whether everything could be entered. What a page does not even offer to choose is refused by the page itself */
    private boolean fill(Tab tab, JsonNode fields, Step step) {
      List<String> notOffered = new ArrayList<>();
      for (var input : step.with().properties()) {
        JsonNode field = named(fields, input.getKey());
        JsonNode value = Scenarios.value(input.getValue(), ids::get);
        // A field that shows only for other values is not there for a person, and the page sends it as it is.
        if (field.has("when") && control(part(tab), "", field) == null) continue;
        boolean entered = field.has("fields") ? enterList(tab, field, value) : enter(tab, part(tab), "", field, value);
        if (!entered) {
          expect(step.refused() == 400, "the page does not offer " + value + " for " + field.get("label").asText());
          notOffered.add(input.getKey());
        }
      }
      // If the step is about another field, that one has to say so.
      return notOffered.isEmpty() || step.property() != null && !notOffered.contains(step.property());
    }

    /** @param entry the words of the entry that the field belongs to, with a space behind them, or nothing */
    private boolean enter(Tab tab, Tab.Thing inside, String entry, JsonNode field, JsonNode value) {
      Tab.Thing control = control(inside, entry, field);
      expect(control != null, "there is no field " + entry + field.get("label").asText());
      boolean chosen = true;
      if (control.role().equals("combobox")) {
        chosen = control.with("function (text) { const at = [...this.options].findIndex((one, at) => text === null ? at === 0 : one.text === text);"
            + " if (at < 0) return false; this.selectedIndex = at; for (const name of ['input', 'change'])"
            + " this.dispatchEvent(new Event(name, { bubbles: true })); return true; }", value.isNull() ? null : wordOf(field, value)).asBoolean();
      } else if (control.role().equals("checkbox")) {
        if (control.with("function () { return this.checked; }").asBoolean() != value.asBoolean()) control.click();
      } else {
        control.type(value.isNull() ? "" : value.isNumber() ? value.decimalValue().toPlainString() : value.asText());
      }
      tab.settle();
      return chosen;
    }

    /** Leaves exactly these entries in a list. */
    private boolean enterList(Tab tab, JsonNode field, JsonNode value) {
      String name = inSentence(field.get("entry").asText());
      Tab.Thing list = list(tab, field);
      expect(list != null, "there is no list " + field.get("label").asText());
      for (int more = value.size() - entries(list, field).size(); more != 0; more += more > 0 ? -1 : 1) {
        String way = more > 0 ? word("Add {entry}", "entry", name)
            : word("Remove {entry} {number}", "entry", name, "number", entries(list, field).size());
        Tab.Thing pressed = list.find(way, PRESSED);
        expect(pressed != null, "there is no button " + way);
        pressed.click();
        tab.settle();
      }
      boolean entered = true;
      for (int i = 0; i < value.size(); i++) {
        Tab.Thing entry = entries(list, field).get(i);
        for (JsonNode one : field.get("fields")) {
          JsonNode given = value.get(i).path(one.get("name").asText());
          entered &= enter(tab, entry, entry.name() + " ", one, given.isMissingNode() ? JSON.nullNode() : given);
        }
      }
      return entered;
    }

    private static Tab.Thing list(Tab tab, JsonNode field) {
      return labelled(part(tab), "", field, "group");
    }

    private List<Tab.Thing> entries(Tab.Thing list, JsonNode field) {
      return list.all("group").stream().filter(one -> entryWords(field).matcher(one.name()).matches()).toList();
    }

    /** What a person reads for a value where there is a choice. */
    private String wordOf(JsonNode field, JsonNode value) {
      if (value.isBoolean()) return value.asBoolean() ? word("Yes") : word("No");
      JsonNode item = entered.get(names.get(value.asText()));
      return field.has("from") && item != null ? item.path(field.path("show").asText()).asText(value.asText())
          : field.path("values").path(value.asText()).asText(value.asText());
    }

    private static Tab.Thing control(Tab tab, JsonNode field) {
      return control(part(tab), "", field);
    }

    private static Tab.Thing control(Tab.Thing inside, String entry, JsonNode field) {
      return labelled(inside, entry, field, FIELDS);
    }

    private static Tab.Thing labelled(Tab.Thing inside, String entry, JsonNode field, String... roles) {
      String label = entry + field.get("label").asText();
      Tab.Thing found = inside.find(label, roles);
      return found != null ? found : inside.find(label + " (optional)", roles);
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
      Resource resource = application.at(step.at()).resource();
      ObjectNode input = JSON.createObjectNode();
      ArrayNode without = JSON.createArrayNode();
      step.with().properties().forEach(one -> {
        if (one.getValue().isNull()) without.add(one.getKey());
        else input.set(one.getKey(), Scenarios.value(one.getValue(), ids::get));
      });
      Resource.Input asked = operation.action ? resource.actions().get(operation.segment()).input() : null;
      boolean sends = operation == Operation.CREATE || operation == Operation.UPDATE
          || asked != null && (asked.required() || !step.with().isEmpty());
      if (operation == Operation.UPDATE) resource.properties().keySet().stream().filter(resource::readOnly).forEach(without::add);
      return tab.value("(async () => {"
          + " const headers = {};"
          + " let body = " + (sends ? input : "undefined") + ";"
          + (step.item() == null ? "" : " const now = await fetch(" + quoted(step.at() + "/" + ids.get(step.item())) + ");"
              + " const item = await now.text();"
              + " if (now.status === 404) return 404;"
              + " if (now.headers.has('etag')) headers['If-Match'] = now.headers.get('etag');"
              + (operation == Operation.UPDATE ? " if (now.ok) body = { ...JSON.parse(item), ...body };"
                  + " for (const name of " + without + ") delete body[name];" : ""))
          + " if (body) { headers['Content-Type'] = 'application/json'; body = JSON.stringify(body); }"
          + " const answer = await fetch(" + quoted(path) + ", { method: " + quoted(operation.method.toUpperCase()) + ", headers, body });"
          + " await answer.text();"
          + " return answer.status;"
          + " })()").asInt();
    }

    /** What the service answers to this person who asks for the item. The browser counts a request as open until its answer is read. */
    private int status(Step step, Tab tab) {
      return tab.value("fetch(" + quoted(step.at() + "/" + ids.get(step.item())) + ").then(answer => answer.text().then(() => answer.status))").asInt();
    }

    /** A page that was open before shows any reason in the same way, so whether the item is gone needs a question of its own. */
    private void agreeOnItem(Step step, Tab tab) {
      boolean gone = status(step, tab) == 404;
      expect(gone == (step.refused() == 404), gone ? "the item is gone" : "the item is still there");
    }

    /** What the page says to a person beside the fields. */
    private static String reasons(Tab tab) {
      StringBuilder reasons = new StringBuilder();
      part(tab).all("alert").forEach(one -> reasons.append(one.text().strip()));
      return reasons.isEmpty() ? "" : ": " + reasons;
    }

    /** Whether the page says at this field why it was refused, and not only what the field is for. */
    private static boolean hasReason(Tab.Thing control, JsonNode field) {
      return control.is("invalid") && !control.description().replace(field.path("schema").path("description").asText(), "").isBlank();
    }

    private boolean refused(Tab tab, Step step, JsonNode fields) {
      if (step.refused() == 0) return false;
      if (step.property() != null) {
        JsonNode field = named(fields, step.property());
        until(() -> {
          Tab.Thing control = place(tab, step, field);
          JsonNode asked = step.place() == null || !field.has("fields") || step.place().split("/").length < 4 ? field
              : named(field.get("fields"), step.place().split("/")[3]);
          return control != null && hasReason(control, asked) ? control : null;
        }, "the page shows no reason at " + step.about());
      } else {
        until(() -> !reasons(tab).isEmpty() || part(tab).all(FIELDS).stream().anyMatch(one -> one.is("invalid") && !one.description().isBlank()) ? true : null,
            "the page shows no reason");
        expect(step.refused() != 412 || part(tab).all(PRESSED).stream().anyMatch(one -> one.name().equals(word("Load the latest state"))), "the page does not offer the latest state");
      }
      return true;
    }

    /** The field that a refusal is about, also in an entry of a list. */
    private Tab.Thing place(Tab tab, Step step, JsonNode field) {
      if (!field.has("fields")) return control(tab, field);
      Tab.Thing list = list(tab, field);
      String[] way = step.place() == null ? new String[0] : step.place().split("/");
      if (list == null || way.length < 4) return list;
      Tab.Thing entry = entries(list, field).get(Integer.parseInt(way[2]));
      return control(entry, entry.name() + " ", named(field.get("fields"), way[3]));
    }

    private static void send(Tab tab, Tab.Thing pressed) {
      pressed.click();
      shown(tab);
    }

    private static void done(Tab tab, String said) {
      until(() -> {
        if (!asks(tab) && tab.page().all("status").stream().anyMatch(one -> one.text().strip().equals(said))) return true;
        String reasons = reasons(tab);
        expect(reasons.isEmpty(), "refused" + reasons);
        return null;
      }, "the page does not say '" + said + "'");
    }

    private void compare(Tab tab, Step step) {
      for (var expected : step.then().properties()) {
        JsonNode field = named(page(step.at()).get("fields"), expected.getKey());
        if (field.has("fields") && expected.getValue().isArray()) {
          compareList(tab, field, expected.getValue());
          continue;
        }
        String shown = text(tab, field);
        expect(shown != null && same(expected.getValue(), shown, field),
            field.get("label").asText() + " must be " + expected.getValue() + ", and the page shows '" + shown + "'");
      }
    }

    /** The entries stand in fields, or in the rows of a table. */
    private void compareList(Tab tab, JsonNode field, JsonNode expected) {
      String label = field.get("label").asText();
      List<List<String>> found = new ArrayList<>();
      Tab.Thing list = list(tab, field);
      if (list != null) {
        for (Tab.Thing entry : entries(list, field)) {
          List<String> texts = new ArrayList<>();
          field.get("fields").forEach(one -> texts.add(entered(control(entry, entry.name() + " ", one))));
          found.add(texts);
        }
      } else {
        Tab.Thing table = part(tab).find(label, "region");
        expect(table != null || expected.isEmpty(), "the page does not show " + label);
        if (table != null) table.all("row").stream().map(row -> row.all("cell")).filter(cells -> !cells.isEmpty())
            .forEach(cells -> found.add(cells.stream().map(Tab.Thing::text).toList()));
      }
      expect(found.size() == expected.size(), label + " must have " + expected.size() + " entries, and the page shows " + found);
      for (int i = 0; i < found.size(); i++) {
        for (int j = 0; j < field.get("fields").size(); j++) {
          JsonNode one = field.get("fields").get(j);
          JsonNode value = expected.get(i).path(one.get("name").asText());
          String shown = found.get(i).get(j);
          expect(value.isMissingNode() ? shown.isEmpty() || shown.equals("–") || shown.equals("false") : same(value, shown, one),
              label + " must hold " + expected + ", and the page shows " + found);
        }
      }
    }

    private static String entered(Tab.Thing control) {
      return control.with("function () { return this.type === 'checkbox' ? String(this.checked) : this.options ? this.value && this.options[this.selectedIndex].text"
          + " : this.value; }").asText();
    }

    /** What stands in the field, or beside the label. */
    private static String text(Tab tab, JsonNode field) {
      Tab.Thing control = control(tab, field);
      if (control != null) return entered(control);
      List<Tab.Thing> lines = part(tab).all("term", "definition");
      for (int i = 0; i + 1 < lines.size(); i++) {
        if (lines.get(i).role().equals("term") && lines.get(i).text().equals(field.get("label").asText())) return lines.get(i + 1).text();
      }
      return null;
    }

    private boolean same(JsonNode expected, String shown, JsonNode field) {
      if (expected.isNull()) return shown.isEmpty() || shown.equals("–");
      if (expected.isObject()) {
        String item = expected.get("item").asText();
        return shown.equals(ids.get(item)) || field.has("show") && shown.equals(entered.get(item).path(field.get("show").asText()).asText());
      }
      if (expected.isBoolean()) return List.of(expected.asText(), expected.asBoolean() ? word("Yes") : word("No")).contains(shown);
      try {
        if (!expected.isNumber()) return shown.equals(wordOf(field, expected));
        return field.has("decimals") && sameInLanguage(expected.decimalValue(), shown, field.get("decimals").asInt())
            || new BigDecimal(shown).compareTo(expected.decimalValue()) == 0;
      } catch (NumberFormatException e) {
        return false;
      }
    }

    /** Whether the digits are those of the number with at least so many decimal places, whatever stands between them. */
    private static boolean sameInLanguage(BigDecimal expected, String shown, int decimals) {
      BigDecimal plain = expected.stripTrailingZeros();
      String digits = plain.setScale(Math.max(decimals, plain.scale())).unscaledValue().abs().toString();
      String found = shown.replaceAll("\\D", "").replaceFirst("^0+(?=\\d)", "");
      return found.equals(digits) && shown.matches("[-−].*") == expected.signum() < 0;
    }
  }
}
