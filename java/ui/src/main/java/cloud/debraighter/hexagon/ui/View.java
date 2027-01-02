package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Nested;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SearchParameters;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a page needs to know, and no more. It is public, so it names what goes into it one by one:
 * nothing about tables, columns, hooks, rules or their context.
 */
final class View {
  /** What a page can use of the schema of a value. */
  private static final List<String> SCHEMA = List.of("type", "enum", "format", "description", "pattern",
      "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "minLength", "maxLength", "minItems", "default");
  private static final Set<String> PLAIN = Set.of("string", "integer", "number", "boolean");
  /** The items on one page, if the contract allows as many. */
  private static final int PAGE = 20;
  private static final Set<String> PAGING = Set.of(SearchParameters.LIMIT, SearchParameters.OFFSET);

  private final Pages.Placed placed;
  private final Declarations declarations;
  private final JsonNode differences;
  private final List<String> problems;
  private final Layout layout;
  private final Words words;
  private final OwnFiles own;

  /**
   * @param words the page's own words, which the first file of an application names for all of them
   * @param own receives the files that the view names
   */
  View(Pages.Placed placed, JsonNode differences, Words words, OwnFiles own, List<String> problems) {
    this.placed = placed;
    this.declarations = placed.declarations();
    this.differences = differences;
    this.problems = problems;
    this.layout = new Layout(problems);
    this.words = words;
    this.own = own;
  }

  /** The view of the file that speaks for the whole application. */
  ObjectNode draw() {
    ObjectNode view = JsonNodeFactory.instance.objectNode();
    view.put("title", differences.path("title").asText(title()));
    words.put(view, differences, problems);
    putPages(view);
    new StartPage(declarations, placed.place(), problems).put(view, differences, words);
    new Texts(declarations, placed.place(), problems).put(view, differences);
    own.putLook(view, differences);
    own.putParts(view, differences);
    return view;
  }

  /** What a part adds to the view of the whole: its pages, its texts and its elements. */
  ObjectNode drawPart() {
    ObjectNode view = JsonNodeFactory.instance.objectNode();
    putPages(view);
    new Texts(declarations, placed.place(), problems).put(view, differences);
    own.putParts(view, differences);
    return view;
  }

  /** The title of the contract. A file that is only made of parts has none, so the name of its folder stands for it. */
  private String title() {
    if (declarations.title() != null || placed.weaveFile() == null) return declarations.title();
    Path folder = placed.weaveFile().toAbsolutePath().normalize().getParent();
    return folder.getFileName() == null ? "Application" : words(folder.getFileName().toString());
  }

  private void putPages(ObjectNode view) {
    Set<String> paths = new LinkedHashSet<>();
    differences.path("pages").fieldNames().forEachRemaining(path -> {
      if (resource(path) == null) problems.add("ui: pages: the contract has no resource " + path);
      else paths.add(path);
    });
    declarations.resources().values().stream().filter(Resource::http).map(Resource::path).forEach(paths::add);
    ArrayNode pages = view.putArray("pages");
    paths.forEach(path -> pages.add(page(resource(path), differences.path("pages").path(path))));
  }

  private Resource resource(String path) {
    Resource resource = declarations.resources().get(path);
    return resource == null || !resource.http() ? null : resource;
  }

  private ObjectNode page(Resource resource, JsonNode own) {
    String where = "ui: " + resource.path();
    ObjectNode page = JsonNodeFactory.instance.objectNode();
    page.put("path", placed.place() + resource.path());
    String last = resource.path().substring(resource.path().lastIndexOf('/') + 1);
    page.put("title", own.path("title").asText(words(last)));
    page.put("item", own.path("item").asText(words(resource.name())));
    page.put("state", resource.state());
    ArrayNode operations = page.putArray("operations");
    resource.operations().stream().filter(operation -> !operation.action).forEach(o -> operations.add(o.segment()));

    page.put("versioned", resource.versioning().expected());
    if (own.path("menu").isBoolean() && !own.path("menu").asBoolean()) page.put("menu", false);
    if (resource.files() != null) {
      ObjectNode files = page.putObject("files");
      resource.files().properties().forEach((word, property) -> files.put(word.word, property));
      files.put("maxBytes", resource.files().maxBytes());
    }

    Map<String, ObjectNode> properties = resource.properties();
    page.set("fields", fields(where, properties, resource.schema(), own.path("fields"), properties));
    ArrayNode list = page.putArray("list");
    own.path("list").forEach(name -> {
      if (!properties.containsKey(name.asText())) {
        problems.add(where + ": list: the contract has no property '" + name.asText() + "'");
      }
      list.add(name);
    });
    if (list.isEmpty()) properties.keySet().stream().filter(name -> !name.equals("id")).forEach(list::add);
    layout.sections(where, own, properties, page);

    ArrayNode search = page.putArray("search");
    resource.parameters().forEach((name, parameter) -> {
      if (PAGING.contains(name)) return;
      // A parameter named like a property looks like it.
      JsonNode mine = properties.containsKey(name) ? own.path("fields").path(name) : null;
      ObjectNode shown = field(where, name, (ObjectNode) parameter.path("schema"), mine);
      layout.valuesOfSearch(parameter.path("schema"), mine, shown);
      if (name.equals(SearchParameters.TEXT)) shown.put("label", words.of("Search"));
      if (name.equals(SearchParameters.SORT)) shown.put("label", words.of("Sort by"));
      search.add(shown.put("required", parameter.path("required").asBoolean()));
    });
    if (resource.parameters().keySet().containsAll(PAGING)) {
      JsonNode limit = resource.parameters().get(SearchParameters.LIMIT).path("schema");
      page.put("limit", Math.min(PAGE, limit.path("maximum").asInt(PAGE)));
    }

    named(where + ": actions", own.path("actions"), resource.actions().keySet(), "action");
    ArrayNode actions = page.putArray("actions");
    resource.actions().forEach((name, transition) -> {
      JsonNode mine = own.path("actions").path(name);
      ObjectNode action = actions.addObject().put("name", name).put("label", mine.path("label").asText(words(name)));
      transition.from().forEach(action.putArray("from")::add);
      if (mine.path("confirm").isTextual()) action.set("confirm", mine.path("confirm"));
      if (transition.together() != null) action.put("together", transition.together().most());
      String place = where + ": actions: " + name;
      if (transition.input() == null) {
        named(place + ": fields", mine.path("fields"), Set.of(), "input");
      } else {
        Resource.Input input = transition.input();
        action.set("fields", fields(place, input.properties(), input.schema(), mine.path("fields"), null));
      }
    });
    parts(where, own.path("parts"), page);
    lists(where, own.path("lists"), page);
    return page;
  }

  /** The lists that an item of the page shows below itself, such as its history, narrowed to what names the item. */
  private void lists(String where, JsonNode own, ObjectNode page) {
    if (!own.isArray()) return;
    ArrayNode shown = page.putArray("lists");
    Searches searches = new Searches(declarations, problems);
    for (int at = 0; at < own.size(); at++) {
      JsonNode entry = own.get(at);
      if (!entry.path("list").isTextual() || !entry.path("by").isTextual()) continue;
      String place = where + ": lists[" + at + "]";
      String path = entry.path("list").asText();
      String by = entry.path("by").asText();
      Resource resource = searches.listed(place, path);
      if (resource == null || !searches.knows(place, resource, by)) continue;
      ObjectNode list = shown.addObject().put("list", placed.place() + path).put("by", by);
      if (entry.path("label").isTextual()) list.put("label", entry.path("label").asText());
      list.set("where", searches.chosen(place, resource, entry.path("where")));
    }
  }

  /** The parts that an item of the page shows: only those that ui.yaml names. */
  private void parts(String where, JsonNode own, ObjectNode page) {
    if (!own.isArray()) return;
    ArrayNode shown = page.putArray("parts");
    for (JsonNode name : own) {
      if (!name.isTextual()) continue;
      if (differences.path("parts").has(name.asText())) shown.add(name.asText());
      else problems.add(where + ": parts: there is no part '" + name.asText() + "'");
    }
  }

  /** @param item the properties of the item whose fields these are, or null for an entry or an input; the id of an item gets no field */
  private ArrayNode fields(
      String where, Map<String, ObjectNode> properties, JsonNode schema, JsonNode own, Map<String, ObjectNode> item) {
    named(where + ": fields", own, properties.keySet(), "property");
    Set<String> required = new HashSet<>();
    schema.path("required").forEach(name -> required.add(name.asText()));
    ArrayNode fields = JsonNodeFactory.instance.arrayNode();
    properties.forEach((name, property) -> {
      if (item != null && name.equals("id")) return;
      ObjectNode field = field(where, name, property, own.path(name))
          .put("required", required.contains(name)).put("readOnly", property.path("readOnly").asBoolean());
      String place = where + ": fields: " + name;
      entries(place, property, schema, own.path(name), field);
      layout.tones(place, property, own.path(name), field);
      layout.values(place, property, own.path(name), field);
      layout.decimals(place, property, own.path(name), field);
      layout.when(place, name, own.path(name), item, field);
      fields.add(field);
    });
    return fields;
  }

  /** A page can enter a list whose entries are objects of single values. What else a list may hold it only shows. */
  private void entries(String where, ObjectNode property, JsonNode root, JsonNode own, ObjectNode field) {
    JsonNode entry = Nested.resolved(property.path("items"), root);
    Map<String, ObjectNode> inside = new LinkedHashMap<>();
    entry.path("properties").properties().forEach(one -> {
      if (Nested.resolved(one.getValue(), root) instanceof ObjectNode known) inside.put(one.getKey(), known);
    });
    boolean entered = Resource.type(property).equals("array") && !inside.isEmpty()
        && inside.values().stream().allMatch(one -> PLAIN.contains(Resource.type(one)));
    if (!entered) {
      if (own.has("fields") || own.has("entry")) problems.add(where + ": only a list of objects with single values has fields and an entry");
      return;
    }
    String reference = property.path("items").path("$ref").asText();
    String name = reference.isEmpty() ? "Entry" : words(reference.substring(reference.lastIndexOf('/') + 1));
    field.put("entry", own.path("entry").asText(name));
    JsonNode others = entry.path("additionalProperties");
    if (others.isBoolean() && !others.asBoolean() && entry.path("patternProperties").isEmpty()) field.put("closed", true);
    field.set("fields", fields(where, inside, entry, own.path("fields"), null));
  }

  /** @param own the differences, or null if there cannot be any */
  private ObjectNode field(String where, String name, ObjectNode property, JsonNode own) {
    ObjectNode field = JsonNodeFactory.instance.objectNode().put("name", name);
    ObjectNode schema = field.putObject("schema");
    SCHEMA.stream().filter(property::has).forEach(keyword -> schema.set(keyword, property.get(keyword)));
    schema.put("type", Resource.type(property));
    boolean refers = own != null && own.has("from");
    if (refers) reference(where + ": fields: " + name, property, own, field);
    String fallback = words(refers ? name.replaceAll("(?<=.)Id$", "") : name);
    return field.put("label", own == null ? fallback : own.path("label").asText(fallback));
  }

  private void reference(String where, ObjectNode property, JsonNode own, ObjectNode field) {
    String path = own.path("from").asText();
    Resource other = resource(path);
    if (other == null) {
      problems.add(where + ": from: the contract has no resource " + path);
      return;
    }
    if (!other.operations().contains(Operation.LIST)) {
      problems.add(where + ": from: " + path + " has no list to choose from");
    }
    if (!Resource.type(property).equals("string")) {
      problems.add(where + ": from: an id is a text, this property is not");
    }
    String show = own.path("show").asText(other.properties().entrySet().stream()
        .filter(entry -> !entry.getKey().equals("id") && Resource.type(entry.getValue()).equals("string"))
        .map(Map.Entry::getKey).findFirst().orElse("id"));
    if (!other.properties().containsKey(show)) {
      problems.add(where + ": show: " + path + " has no property '" + show + "'");
    }
    field.put("from", placed.place() + path).put("show", show);
  }

  private void named(String where, JsonNode own, Set<String> known, String kind) {
    own.fieldNames().forEachRemaining(name -> {
      if (!known.contains(name)) problems.add(where + ": the contract has no " + kind + " '" + name + "'");
    });
  }

  /** The name as a person reads it: bookId becomes Book id, leave-requests becomes Leave requests. */
  static String words(String name) {
    String text = name.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replaceAll("[-_]", " ").toLowerCase(Locale.ROOT);
    if (text.isEmpty()) return text;
    // The whole first sign, as every build writes it in capitals: ß becomes SS, and a sign beyond 16 bits counts.
    int first = Character.charCount(text.codePointAt(0));
    return text.substring(0, first).toUpperCase(Locale.ROOT) + text.substring(first);
  }
}
