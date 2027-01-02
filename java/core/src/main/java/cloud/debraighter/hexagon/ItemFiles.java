package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * The items of a resource are files, such as photos and receipts, each at an item of another resource.
 *
 * @param of the path of the resource at whose items the files lie
 * @param properties the property that holds what the word says, for each word that the weave file uses
 * @param maxBytes how many bytes one file may hold
 */
public record ItemFiles(String of, Map<Word, String> properties, int maxBytes) {
  /** What the application knows of a file and a caller may see, each in a property of its own. */
  public enum Word {
    ITEM, CONTENT, TYPE, NAME, SIZE, AT;

    /** As the weave file writes it. */
    public final String word = name().toLowerCase(java.util.Locale.ROOT);
  }

  /** A store that keeps the content of each file beside its item. */
  public interface Contents {
    /** The content of the file with this id, or null where it is gone. */
    byte[] content(String id);
  }

  /** What a weave file says of files. */
  record Specification(String of, String item, String content, String type, String name, String size, String at, Integer maxBytes) {
    ItemFiles files() {
      Map<Word, String> properties = new EnumMap<>(Word.class);
      for (Word one : Word.values()) {
        String property = switch (one) {
          case ITEM -> item;
          case CONTENT -> content;
          case TYPE -> type;
          case NAME -> name;
          case SIZE -> size;
          case AT -> at;
        };
        if (property != null) properties.put(one, property);
      }
      return new ItemFiles(of, properties, maxBytes == null ? DEFAULT_MAX_BYTES : maxBytes);
    }
  }

  /** Ten mebibytes: a photo of a phone as it was taken, or a scan of several pages. */
  private static final int DEFAULT_MAX_BYTES = 10_485_760;

  /** A file is added, read and removed, and never changed. */
  private static final Set<Operation<?, ?>> OFFERED = Set.of(Operation.LIST, Operation.READ, Operation.CREATE, Operation.DELETE);

  /**
   * Somebody has uploaded the file, and it comes from the address of the application. So a browser that opens it lets it
   * run nothing, load nothing and stand in no frame.
   */
  private static final String POLICY =
      "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; sandbox";

  private static final DateTimeFormatter MILLISECONDS = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

  /** The property of a word that every resource of files has, such as its content. */
  public String property(Word word) {
    return properties.get(word);
  }

  /** How many bytes the largest content takes in a request: base64 writes three bytes as four signs. */
  public int maxWrittenBytes() {
    return (maxBytes + 2) / 3 * 4;
  }

  /**
   * Takes the content out of a new file and puts in what only the application knows of it.
   *
   * @return the bytes that the item brought along. Only the one way in which base64 writes them counts
   */
  public byte[] take(ObjectNode item) {
    String property = property(Word.CONTENT);
    String written = item.path(property).asText();
    byte[] content = decoded(written);
    if (content == null) throw Problem.notBase64(property);
    if (content.length > maxBytes) throw new Problem(413, "A file may hold " + maxBytes + " bytes at most");
    item.remove(property);
    if (properties.containsKey(Word.SIZE)) item.put(property(Word.SIZE), content.length);
    if (properties.containsKey(Word.AT)) item.put(property(Word.AT), MILLISECONDS.format(Instant.now()));
    return content;
  }

  private static byte[] decoded(String written) {
    try {
      byte[] content = Base64.getDecoder().decode(written);
      return Base64.getEncoder().encodeToString(content).equals(written) ? content : null;
    } catch (IllegalArgumentException notBase64) {
      return null;
    }
  }

  /** The form that the contents have: each file in the type that it came with. */
  List<DocumentForm> forms(List<String> mediaTypes, Contents contents) {
    return mediaTypes.stream()
        .map(type -> new DocumentForm(type, item -> item.path(property(Word.TYPE)).asText().equals(type), item -> written(type, item, contents)))
        .toList();
  }

  private DocumentForm.Written written(String type, ObjectNode item, Contents contents) {
    String id = item.path("id").asText();
    byte[] content = contents.content(id);
    if (content == null) throw Problem.notFound(id);
    String name = properties.containsKey(Word.NAME) ? item.path(property(Word.NAME)).asText() : "";
    return new DocumentForm.Written(type,
        Map.of("Content-Security-Policy", POLICY, "Content-Disposition", FileName.disposition(name)), content);
  }

  /**
   * Finds what does not fit the contract and the rest of the weave file.
   *
   * @param entries the contracts of the resources whose items lie in tables
   */
  List<String> problems(String path, Contract.Entry entry, String driven, Declarations.Special special, Map<String, Contract.Entry> entries) {
    List<String> problems = new ArrayList<>();
    wordsBeside(special).forEach(word -> problems.add("'" + word + "' has no effect beside files"));
    if (!driven.equals(Registry.SQL)) problems.add("they need the driven adapter '" + Registry.SQL + "'");
    if (of.equals(path)) problems.add("a file is not at a file");
    if (!entries.containsKey(of)) problems.add(of + " is no resource of this file with the driven adapter '" + Registry.SQL + "'");
    entry.operations().stream().filter(operation -> !OFFERED.contains(operation))
        .forEach(operation -> problems.add("the contract offers '" + operation.segment() + "', but nobody changes a file"));
    if (entry.versioning().answered()) problems.add("nobody changes a file, so it has no ETag");
    Set<String> known = new HashSet<>();
    properties.values().stream().filter(property -> !known.add(property)).distinct()
        .forEach(property -> problems.add("'" + property + "' is named twice"));
    String item = property(Word.ITEM);
    if (special.references().containsKey(item)) problems.add("'" + item + "' already names the item, so it is no reference");
    String content = property(Word.CONTENT);
    if (special.columns().containsKey(content)) problems.add("'" + content + "' lies beside the item, so it has no column");
    typesProblem(entry).ifPresent(problems::add);
    properties.forEach((word, property) -> wordProblem(entry, word, property).ifPresent(problem -> problems.add("'" + property + "': " + problem)));
    return problems;
  }

  private static List<String> wordsBeside(Declarations.Special special) {
    List<String> words = new ArrayList<>();
    if (special.state() != null) words.add("state");
    if (special.groups() != null) words.add("groups");
    if (special.history() != null) words.add("history");
    Map<String, Map<String, ?>> rows = special.rowWords();
    Stream.of("totals", "numbers", "actions", "receive", "send").filter(word -> !rows.get(word).isEmpty()).forEach(words::add);
    return words;
  }

  /** The contract names the types of the files twice: a caller may send these, and gets one of them back. */
  private Optional<String> typesProblem(Contract.Entry entry) {
    String property = property(Word.TYPE);
    JsonNode schema = entry.properties().get(property);
    Set<String> allowed = new TreeSet<>();
    if (schema != null) schema.path("enum").forEach(type -> allowed.add(type.asText()));
    if (allowed.isEmpty()) return Optional.of("'" + property + "': the contract has to list the media types that it allows, as an enum");
    if (!entry.operations().contains(Operation.READ)) {
      return Optional.of("the contract has to offer the reading of one item, which answers its content");
    }
    Set<String> answered = new TreeSet<>(entry.documentTypes());
    return allowed.equals(answered) ? Optional.empty()
        : Optional.of("reading one item has to answer application/json and the types of '" + property + "', which are " + allowed
            + ", and it answers " + answered);
  }

  private static Optional<String> wordProblem(Contract.Entry entry, Word word, String property) {
    JsonNode schema = entry.properties().get(property);
    if (schema == null) return Optional.of("the contract has no such property");
    if (property.equals("id")) return Optional.of("'id' names the file itself");
    return typeProblem(word, schema).or(() -> writingProblem(entry, word, property, schema));
  }

  private static Optional<String> typeProblem(Word word, JsonNode schema) {
    String type = Resource.type(schema);
    if (word == Word.SIZE) {
      return type.equals("integer") ? Optional.empty() : Optional.of("it holds a count of bytes, so it has to be an integer");
    }
    if (!type.equals("string")) return Optional.of("the property is no text");
    String format = schema.path("format").asText();
    if (word == Word.AT && !format.equals("date-time")) return Optional.of("it holds a time, so its format has to be date-time");
    return word == Word.CONTENT && !format.equals("byte") && !schema.path("contentEncoding").asText().equals("base64")
        ? Optional.of("it holds bytes, so it needs the format byte or the contentEncoding base64") : Optional.empty();
  }

  /** Who writes a property, and who reads it. */
  private static Optional<String> writingProblem(Contract.Entry entry, Word word, String property, JsonNode schema) {
    boolean readOnly = schema.path("readOnly").asBoolean();
    if (word == Word.SIZE || word == Word.AT) {
      return readOnly ? Optional.empty() : Optional.of("the application gives its value, so it has to be read-only");
    }
    if (readOnly) return Optional.of("whoever adds a file gives its value, so it must not be read-only");
    if (word == Word.CONTENT && !schema.path("writeOnly").asBoolean()) {
      return Optional.of("no item shows the content, so it has to be write-only");
    }
    boolean required = entry.schema().path("required").valueStream().anyMatch(one -> one.asText().equals(property));
    return word != Word.NAME && !required ? Optional.of("the contract has to require it") : Optional.empty();
  }

  /**
   * Finds what does not fit the resource at whose items the files lie, once all are read.
   *
   * @param resource the one whose items are these files
   */
  List<String> sourceProblems(Resource resource, Resource source) {
    List<String> problems = new ArrayList<>();
    if (source.files() != null) problems.add("the items of " + of + " are files themselves");
    if (source.history() != null) problems.add(of + " is a history, and nobody adds a file to an entry");
    if (source.own() != null && !source.own().all().everybody() && resource.own() == null) {
      problems.add("not everybody sees the items of " + of + ", so the files need an 'own' too");
    }
    return problems;
  }
}
