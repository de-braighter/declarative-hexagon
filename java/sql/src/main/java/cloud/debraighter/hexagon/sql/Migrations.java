package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.Nested;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.YamlFiles;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The file that says what has happened to the data where the contract alone does not. */
final class Migrations {
  /** A table, or one of its columns. */
  record Place(String table, String column) {
    static Place of(String text) {
      int dot = text.indexOf('.');
      return dot < 0 ? new Place(text, null) : new Place(text.substring(0, dot), text.substring(dot + 1));
    }

    String last() {
      return column == null ? table : column;
    }

    @Override
    public String toString() {
      return column == null ? table : table + "." + column;
    }
  }

  /**
   * @param fingerprint what the entry says, so that a later change is noticed
   * @param words the text that the fingerprint is taken of, which the database keeps for an older version
   */
  record Entry(String name, Map<Place, String> rename, Map<Place, JsonNode> fill, Map<Place, Map<String, String>> values,
      List<Place> drop, List<Place> keep, String fingerprint, String words) {}

  private static final ObjectMapper YAML = YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

  private static final ObjectMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

  private final List<Entry> entries = new ArrayList<>();
  private final List<String> problems = new ArrayList<>();

  /** @param file or null if nothing has happened */
  Migrations(Path file) {
    if (file == null) return;
    try (InputStream schema = Migrations.class.getResourceAsStream("/migrations.schema.json")) {
      JsonNode tree = YamlFiles.tree(YAML, file);
      if (tree.isMissingNode() || tree.isNull()) return;
      JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(schema).validate(tree).stream()
          .map(mistake -> "migrations: " + mistake.getMessage()).sorted().distinct().forEach(problems::add);
      // What has a wrong form cannot be understood, but the other entries can.
      tree.properties().stream().filter(entry -> entry.getValue().isObject())
          .forEach(entry -> entries.add(entry(entry.getKey(), entry.getValue())));
    } catch (IOException e) {
      problems.add("migrations: " + e.getMessage());
    }
  }

  List<Entry> entries() {
    return entries;
  }

  private static Entry entry(String name, JsonNode says) {
    Map<Place, String> rename = new LinkedHashMap<>();
    says.path("rename").properties().forEach(one -> rename.put(Place.of(one.getKey()), one.getValue().asText()));
    Map<Place, JsonNode> fill = new LinkedHashMap<>();
    says.path("fill").properties().forEach(one -> fill.put(Place.of(one.getKey()), one.getValue()));
    Map<Place, Map<String, String>> values = new LinkedHashMap<>();
    says.path("values").properties().forEach(one -> {
      Map<String, String> texts = new LinkedHashMap<>();
      one.getValue().properties().forEach(text -> texts.put(text.getKey(), text.getValue().asText()));
      values.put(Place.of(one.getKey()), texts);
    });
    String words = says.toString();
    return new Entry(name, rename, fill, values, places(says.path("drop")), places(says.path("keep")), fingerprint(words), words);
  }

  /**
   * An entry that the database keeps the words of, as this build reads them, or null if it cannot: if the words are
   * not those of the fingerprint, or say what this build does not know, such as a verb of a later build.
   */
  static Entry recorded(String name, String fingerprint, String words) {
    if (words == null || !fingerprint(words).equals(fingerprint)) return null;
    try (InputStream schema = Migrations.class.getResourceAsStream("/migrations.schema.json")) {
      JsonNode says = JSON.readTree(words);
      JsonNode file = JSON.createObjectNode().set(name, says);
      if (!says.isObject() || !JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(schema).validate(file).isEmpty()) {
        return null;
      }
      Entry read = entry(name, says);
      // The words stay those that ran, whatever this build would write of them.
      return new Entry(name, read.rename(), read.fill(), read.values(), read.drop(), read.keep(), fingerprint, words);
    } catch (IOException unreadable) {
      return null;
    }
  }

  private static List<Place> places(JsonNode names) {
    List<Place> places = new ArrayList<>();
    names.forEach(name -> places.add(Place.of(name.asText())));
    return places;
  }

  static String fingerprint(String text) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The type of the contract for a value of the file. */
  static String type(JsonNode value) {
    return value.isArray() ? "array" : value.isObject() ? "object" : value.isBoolean() ? "boolean" : value.isIntegralNumber() ? "integer" : value.isNumber() ? "number" : "string";
  }

  static String shown(JsonNode value) {
    return value.isContainerNode() ? Nested.text(value) : value.asText();
  }

  /** A whole number is a number too. */
  static boolean fits(String type, String column) {
    return type.equals(column) || type.equals("integer") && column.equals("number");
  }

  /**
   * What is known of a column at some time.
   *
   * @param type of the contract, or null if nobody knows it any more
   * @param texts the texts that may stand there, or null for any
   * @param needed whether a row without a value would stop the application
   */
  private record Known(String type, Set<String> texts, boolean needed) {
    static final Known NOTHING = new Known(null, null, false);

    static Known of(Resource resource, String property, JsonNode schema) {
      Set<String> texts = schema.has("enum") && !Nested.is(Resource.type(schema)) ? new HashSet<>() : null;
      if (texts != null) schema.path("enum").forEach(text -> texts.add(text.asText()));
      boolean needed = false;
      for (JsonNode required : resource.schema().path("required")) {
        needed |= required.asText().equals(property) && !schema.has("default");
      }
      if (mayBeNothing(schema)) needed = false;
      return new Known(Resource.type(schema), texts, needed);
    }

    private static boolean mayBeNothing(JsonNode schema) {
      boolean type = false;
      for (JsonNode one : schema.path("type")) type |= one.asText().equals("null");
      boolean word = !schema.has("enum");
      for (JsonNode one : schema.path("enum")) word |= one.isNull();
      return type && word;
    }

    /** When two resources share a column. */
    Known and(Known other) {
      Set<String> both = texts == null || other.texts == null ? null : new HashSet<>(texts);
      if (both != null) both.addAll(other.texts);
      return new Known(type, both, needed || other.needed);
    }

    /** Before these texts were replaced they could stand there too. */
    Known before(Set<String> replaced) {
      if (texts == null) return this;
      Set<String> more = new HashSet<>(texts);
      more.addAll(replaced);
      return new Known(type, more, needed);
    }
  }

  /**
   * The mistakes that show without a database. It walks from the tables of today back to those of
   * yesterday: what an entry has made must be there when it has run, and must be right today unless a
   * later entry changes it. An old name that never existed cannot be seen here, but then the new one is
   * missing at the start.
   */
  List<String> check(List<Resource> resources) {
    Map<String, Map<String, Known>> then = new HashMap<>();
    for (Resource resource : resources) {
      Map<String, Known> columns = then.computeIfAbsent(resource.table(), table -> new HashMap<>());
      resource.properties().forEach((property, schema) ->
          columns.merge(resource.columns().get(property), Known.of(resource, property, schema), Known::and));
    }
    Set<String> anything = new HashSet<>(); // tables of which nobody knows the columns any more
    for (Entry entry : entries.reversed()) {
      String at = "migrations: " + entry.name() + ": ";
      beforeKeepAndDrop(entry, then, anything, at);
      beforeValuesAndFill(entry, then, anything, at);
      beforeRename(entry, then, anything, at);
      twice(entry, at);
    }
    return problems;
  }

  private void beforeKeepAndDrop(Entry entry, Map<String, Map<String, Known>> then, Set<String> anything, String at) {
    entry.drop().stream().filter(entry.keep()::contains).forEach(place -> problems.add(at + "drops and keeps " + place));
    for (Place place : entry.drop()) {
      Known known = place.column() == null ? null : then.getOrDefault(place.table(), Map.of()).get(place.column());
      if (known != null && known.needed()) {
        problems.add(at + "drops " + place + ", but the contract requires it, and no later entry fills it");
      }
    }
    for (List<Place> gone : List.of(entry.keep(), entry.drop())) {
      for (Place place : gone) {
        if (place.column() == null) {
          if (then.putIfAbsent(place.table(), new HashMap<>()) == null) anything.add(place.table());
        } else if (!then.containsKey(place.table())) {
          problems.add(at + missing(place, "table '" + place.table() + "'"));
        } else {
          then.get(place.table()).putIfAbsent(place.column(), Known.NOTHING);
        }
      }
    }
  }

  private void beforeValuesAndFill(Entry entry, Map<String, Map<String, Known>> then, Set<String> anything, String at) {
    entry.values().forEach((place, texts) -> {
      Known known = known(then, anything, place, at);
      if (known == null || known.type() == null) return;
      if (!known.type().equals("string")) {
        problems.add(at + place + " has the type " + known.type() + ", and values are for texts");
        return;
      }
      texts.values().forEach(text -> mayStand(known, place, text, at));
      then.get(place.table()).put(place.column(), known.before(texts.keySet()));
    });
    entry.fill().forEach((place, value) -> {
      Known known = known(then, anything, place, at);
      if (known == null || known.type() == null) return;
      if (!fits(type(value), known.type())) {
        problems.add(at + place + " has the type " + known.type() + ", and '" + shown(value) + "' has the type " + type(value));
      } else {
        mayStand(known, place, value.asText(), at);
      }
      then.get(place.table()).put(place.column(), new Known(known.type(), known.texts(), false));
    });
  }

  private void mayStand(Known known, Place place, String text, String at) {
    if (known.texts() != null && !known.texts().contains(text)) {
      problems.add(at + "the contract does not know '" + text + "' for " + place + ", and no later entry replaces it");
    }
  }

  private void beforeRename(Entry entry, Map<String, Map<String, Known>> then, Set<String> anything, String at) {
    Map<Place, Known> columns = new HashMap<>();
    Map<String, Map<String, Known>> tables = new HashMap<>();
    entry.rename().forEach((place, name) -> {
      if (place.column() != null) {
        Known known = known(then, anything, new Place(place.table(), name), at);
        if (known != null) columns.put(place, known);
      } else if (!then.containsKey(name)) {
        problems.add(at + missing(place, "table '" + name + "'"));
      } else {
        tables.put(place.table(), then.get(name));
        if (anything.contains(name)) anything.add(place.table());
      }
    });
    // All new names go before an old one comes, so that two may change places.
    entry.rename().forEach((place, name) -> {
      if (place.column() != null && then.containsKey(place.table())) then.get(place.table()).remove(name);
    });
    columns.forEach((place, known) -> then.get(place.table()).put(place.column(), known));
    entry.rename().forEach((place, name) -> {
      if (place.column() == null) then.remove(name);
    });
    then.putAll(tables);
  }

  /** Two old names cannot become the same new one. */
  private void twice(Entry entry, String at) {
    Set<Place> targets = new HashSet<>();
    entry.rename().forEach((place, name) -> {
      Place target = place.column() == null ? new Place(name, null) : new Place(place.table(), name);
      if (!targets.add(target)) problems.add(at + "two names become " + target);
    });
  }

  /** What is known of a column at this time, or null if there is no such column. */
  private Known known(Map<String, Map<String, Known>> then, Set<String> anything, Place place, String at) {
    Map<String, Known> columns = then.get(place.table());
    if (columns == null) {
      problems.add(at + missing(place, "table '" + place.table() + "'"));
      return null;
    }
    Known known = columns.get(place.column());
    if (known != null) return known;
    if (anything.contains(place.table())) return Known.NOTHING;
    problems.add(at + missing(place, "column " + place));
    return null;
  }

  private static String missing(Place place, String what) {
    return place + ": there is no " + what + " after this entry. If a later version has given it up, an entry has to drop or keep it";
  }

  /** The columns of the tables that the resources want. */
  static Map<String, Map<String, String>> wanted(List<Resource> resources) {
    Map<String, Map<String, String>> wanted = new LinkedHashMap<>();
    for (Resource resource : resources) {
      Map<String, String> columns = wanted.computeIfAbsent(resource.table(), table -> new LinkedHashMap<>());
      resource.properties().forEach((property, schema) -> columns.put(resource.columns().get(property), Resource.type(schema)));
    }
    return wanted;
  }
}
