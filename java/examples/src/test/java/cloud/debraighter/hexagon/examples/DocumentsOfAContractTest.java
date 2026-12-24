package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.documents.DeclaredDocuments;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Documents against a contract with an object and lists, which the standard store does not hold. So the documents are
 * checked with the declarations alone, as the weaver does it before any part is built.
 */
class DocumentsOfAContractTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String LEAST_ITEM = "{\"id\": \"1\", \"name\": \"Ada\"}";
  private static final String THING = """
      Thing:
        type: object
        required: [id, name]
        properties:
          id: { type: string, readOnly: true }
          name: { type: string }
          total: { type: number }
          day: { type: string, format: date }
          password: { type: string, writeOnly: true }
          e-mail: { type: string }
          customer: { type: object, properties: { name: { type: string } } }
          lines: { type: array, items: { type: object, properties: { text: { type: string }, amount: { type: number } } } }
          tags: { type: array, items: { type: string } }
      """;

  @TempDir Path directory;
  private final DeclaredDocuments documents = new DeclaredDocuments();

  private static String contract(String schemas) {
    String thing = "{ $ref: \"#/components/schemas/Thing\" }";
    String answer = "{ description: OK, content: { application/json: { schema: " + thing + " } } }";
    return "openapi: 3.1.0\ninfo: { title: Things, version: 1.0.0 }\npaths:\n  /things:\n"
        + "    get: { responses: { \"200\": { description: OK, content: { application/json: { schema: { type: array, items: " + thing + " } } } } } }\n"
        + "    post:\n      requestBody: { required: true, content: { application/json: { schema: " + thing + " } } }\n"
        + "      responses: { \"201\": " + answer + " }\n"
        + "  /things/{id}:\n    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]\n"
        + "    get: { responses: { \"200\": " + answer + " } }\ncomponents:\n  schemas:\n" + schemas.indent(4);
  }

  /** The problems of the documents of /things, written as the body of that entry, with ~ for a line break. */
  private List<String> problems(String schemas, String file) throws IOException {
    Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\ndocuments: documents.yaml\nresources:\n  /things: {}\n");
    Files.writeString(directory.resolve("openapi.yaml"), contract(schemas));
    Files.writeString(directory.resolve("documents.yaml"), file);
    Declarations declarations = Declarations.read(directory.resolve("weave.yaml"));
    List<String> problems = new ArrayList<>(declarations.problems());
    assertEquals(List.of(), problems);
    documents.check(declarations, problems);
    return problems;
  }

  private static String entry(String definition) {
    return "documents:\n  /things:\n" + definition.replace("~", "\n").indent(4);
  }

  private String kinds(String item) throws IOException {
    Object blocks = documents.model("/things", (ObjectNode) JSON.readTree(item)).get("blocks");
    return ((List<?>) blocks).stream().map(block -> String.valueOf(((Map<?, ?>) block).get("kind"))).reduce("", (all, kind) -> all + kind + " ").trim();
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      body: '{customer.name}'                                                   | paragraph
      body:~  - table: lines                                                    | ''
      body:~  - each: lines~    text: '{text}'                                  | ''
      body:~  - if: total~    body:~      - if: total > 100~        text: Much  | ''
      title: Only a title                                                       | fields heading heading
      page: { landscape: true }                                                 | fields heading heading
      footer: '{title} # # {page} / {pages}'~body: x                            | paragraph
      """)
  void anItemOfTheRequiredPropertiesAloneGetsItsDocument(String definition, String kinds) throws IOException {
    assertEquals(List.of(), problems(THING, entry(definition.replace('#', '|'))));
    assertEquals(kinds, kinds(LEAST_ITEM));
  }

  @Test
  void theDefaultDocumentShowsWhatAPathCanReadAndAReaderMaySee() throws IOException {
    assertEquals(List.of(), problems(THING, "documents:\n  /things: {}\n"));
    String fields = JSON.writeValueAsString(documents.model("/things", (ObjectNode) JSON.readTree(LEAST_ITEM)));
    assertTrue(fields.contains("\"label\":\"Customer name\""), fields);
    assertTrue(!fields.contains("Password") && !fields.contains("mail"), fields);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      body:~  - if: total > 100~    text: Much             | for data that holds only what it must: body[1]:
      body:~  - table: lines~    columns: { A: amount }~    totals: { B: total } | body[1]:
      body:~  - row: [a, b]~    widths: [1]                | body[1]:
      body:~  - fields: { Name: name }~    align: right    | body[1]:
      body:~  - row: ['---', b]                            | body[1]
      header: 'a # b # c # d'~body: x                      | header:
      page: { margin: 200 }~body: x                        | page:
      theme: { locale: '!!' }~body: x                      | theme:
      body: '![](logo.png)'                                | body[1]:
      footer: '{page # int}'~body: x                       | footer[1]: "page" is not in the shape of the data
      footer:~  - if: page~    text: x                     | footer[1]: "page" is not in the shape of the data
      body:~  - fields: { Name: name # money }             | body[1]:
      body:~  - fields: { Day: name # date }               | body[1]:
      body:~  - if: name > 1~    text: x                   | body[1]:
      body: '{customer}'                                   | body[1]:
      body:~  - if: total > 100~    fields: { D: name # date } | with every block shown: body[1]:
      body:~  - table: customer                            | body[1]: "customer" is not a list in the shape of the data
      body: '{customer.nam}'                               | body[1]: "customer.nam" is not in the shape of the data
      """)
  void whatOnlyABuildFindsIsAMistakeOfTheStart(String definition, String mistake) throws IOException {
    List<String> problems = problems(THING, entry(definition.replace('#', '|')));
    assertEquals(1, problems.size(), problems.toString());
    assertTrue(problems.get(0).startsWith("documents: /things: " + mistake), problems.get(0));
    assertEquals(List.of(), documents.paths());
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      lines: { type: array, items: { type: object } }                                         | body:~  - table: lines~    columns: { Text: text }
      lines: { type: array, items: { type: object, additionalProperties: { type: string } } } | body:~  - table: lines~    columns: { Text: text }
      lines: { type: [array, 'null'], items: { $ref: '#/components/schemas/Line' } }          | body:~  - table: lines~    columns: { Text: text }
      lines: { type: [array, 'null'], items: { $ref: '#/components/schemas/Line' } }          | title: Default
      sub: { allOf: [ { $ref: '#/components/schemas/Line' } ], properties: { code: { type: string } } } | body: '{sub.code} {sub.text}'
      sub: { $ref: '#/components/schemas/Alias' }                                             | body: '{sub.text}'
      """)
  void theContractIsReadAsItIsWritten(String property, String definition) throws IOException {
    String schemas = "Line: { type: object, properties: { text: { type: string } } }\nAlias: { $ref: \"#/components/schemas/Line\" }\n"
        + "Thing:\n  type: object\n  required: [id]\n  properties:\n    id: { type: string, readOnly: true }\n    " + property + "\n";
    assertEquals(List.of(), problems(schemas, entry(definition)));
    documents.model("/things", (ObjectNode) JSON.readTree("{\"id\": \"1\"}"));
  }

  @Test
  void aReferenceToAReferenceIsFollowedSoATypoBelowItIsFound() throws IOException {
    String schemas = "Line: { type: object, properties: { text: { type: string } } }\nAlias: { $ref: \"#/components/schemas/Line\" }\n"
        + "Thing:\n  type: object\n  required: [id]\n  properties:\n    id: { type: string, readOnly: true }\n    sub: { $ref: \"#/components/schemas/Alias\" }\n";
    assertEquals(List.of("documents: /things: body[1]: \"sub.txt\" is not in the shape of the data"), problems(schemas, entry("body: '{sub.txt}'")));
  }

  @Test
  void aMisspeltKeyIsNamedOnceAndAFileWithoutDocumentsIsAMistake() throws IOException {
    List<String> misspelt = problems(THING, entry("body:~  - feilds: { Name: name }"));
    assertEquals(1, misspelt.size(), misspelt.toString());
    assertTrue(misspelt.get(0).contains("feilds"), misspelt.get(0));
    assertEquals(1, problems(THING, "{}\n").size());
    // A condition is an expression, and `true` is none: the schema refuses it, as the build would.
    assertTrue(!problems(THING, entry("body:~  - if: true~    text: x")).isEmpty());
  }

  @Test
  void theDocumentsAreThoseOfTheApplicationCheckedLast() throws IOException {
    assertEquals(List.of(), problems(THING, entry("body: x")));
    assertEquals(List.of("/things"), documents.paths());
    Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\nresources:\n  /things: {}\n");
    documents.check(Declarations.read(directory.resolve("weave.yaml")), new ArrayList<>());
    assertEquals(List.of(), documents.paths());
    assertEquals(List.of(), problems(THING, entry("body: x")));
    documents.check(Declarations.read(directory.resolve("weave.yaml")), new ArrayList<>(List.of("another problem")));
    assertEquals(List.of(), documents.paths());
  }
}
