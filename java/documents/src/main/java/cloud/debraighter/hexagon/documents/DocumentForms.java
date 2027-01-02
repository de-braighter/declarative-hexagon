package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.DocumentForm;
import cloud.debraighter.hexagon.FileName;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/** The media types in which this build writes a document, each with what turns a model into its bytes. */
final class DocumentForms {
  /**
   * The page of a document shows what people have typed, and it comes from the address of the application. So beside its
   * own policy the answer lets it run nothing, send no form, and stand in the frame of no other page.
   */
  private static final Map<String, String> PAGE_HEADERS = Map.of("Content-Security-Policy",
      "default-src 'none'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; sandbox");

  private static final String WORD = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
  private static final String EXCEL = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

  private static final Map<String, Function<Map<String, Object>, DocumentForm.Written>> WRITERS =
      new TreeMap<>(Map.of("text/html", DocumentForms::page, WORD, DocumentForms::wordFile, EXCEL, DocumentForms::excelFile));

  private DocumentForms() {}

  private static DocumentForm.Written page(Map<String, Object> model) {
    return new DocumentForm.Written("text/html; charset=utf-8", PAGE_HEADERS, HtmlPage.of(model).getBytes(StandardCharsets.UTF_8));
  }

  private static DocumentForm.Written file(String mediaType, String extension, Map<String, Object> model, byte[] content) {
    return new DocumentForm.Written(mediaType, Map.of("Content-Disposition", FileName.disposition((String) model.get("title"), extension)), content);
  }

  private static DocumentForm.Written wordFile(Map<String, Object> model) {
    return file(WORD, "docx", model, WordFile.of(model));
  }

  private static DocumentForm.Written excelFile(Map<String, Object> model) {
    return file(EXCEL, "xlsx", model, ExcelFile.of(model));
  }

  /** What is wrong with the media types that a contract declares, one sentence for each that this build does not write. */
  static List<String> mistakes(List<String> mediaTypes) {
    List<String> mistakes = new ArrayList<>();
    for (String type : mediaTypes) {
      if (!WRITERS.containsKey(type)) {
        mistakes.add("the contract declares " + type + " for one item, which this build does not write. It writes " + String.join(", ", WRITERS.keySet()));
      }
    }
    return mistakes;
  }

  /** The forms of these media types. @param model the model of the document of an item */
  static List<DocumentForm> of(List<String> mediaTypes, Function<ObjectNode, Map<String, Object>> model) {
    return mediaTypes.stream().map(type -> new DocumentForm(type, model.andThen(WRITERS.get(type)))).toList();
  }
}
