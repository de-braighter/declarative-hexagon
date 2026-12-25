package cloud.debraighter.hexagon.documents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The page of a document: one text that holds its sheet and its pictures, with no script and no address outside itself,
 * so it can be opened, served, mailed and printed as it is. For a model of the form of
 * schema/document-model.schema.json it is the page that node/documents-html writes, sign for sign; the files
 * html-cases.json and html-model-cases.json of conformance/documents hold the two equal.
 */
public final class HtmlPage {
  /**
   * What a browser may load for the page: its own sheet and the pictures it holds, and nothing else. It is a second
   * wall behind the escaping, so that a fault there runs no script and calls no address.
   */
  private static final String POLICY = "default-src 'none'; style-src 'unsafe-inline'; img-src data:";

  /**
   * How deep the maps and lists of a model may lie in one another. A definition of the deepest rows that a build takes
   * stays below it, and the stack of no runtime ends before it.
   */
  private static final int MOST_NESTED = 500;

  private HtmlPage() {}

  /** A header or a footer; a band without a block leaves no element. */
  private static List<String> band(String tag, Object band, Map<String, Object> theme) {
    List<Object> blocks = HtmlText.list(HtmlText.object(band).get("first"));
    return blocks.isEmpty() ? List.of() : List.of("<" + tag + " class=\"band\">", HtmlBlocks.of(blocks, theme), "</" + tag + ">");
  }

  /**
   * The page of a model, as {@link Documents#model} answers it and schema/document-model.schema.json describes it. Its
   * header and footer are those of the first page, since a page of HTML is one page. A value that no page can hold
   * safely, such as a colour that is no six hexadecimal digits or an alignment that is none of the three, is refused.
   *
   * <p>A model that has not the form of the schema, such as one whose blocks are no list, is refused too; a model that
   * holds itself is not, and ends the stack.
   *
   * @throws IllegalArgumentException with the value that is refused
   */
  public static String of(Map<String, Object> model) {
    Values.refuseTooDeep(model, "the model of a document", MOST_NESTED);
    Map<String, Object> theme = HtmlText.object(model.get("theme"));
    List<String> lines = new ArrayList<>(List.of(
        "<!doctype html>",
        "<html lang=\"" + HtmlText.markup(theme.get("locale")) + "\">",
        "<head>",
        "<meta charset=\"utf-8\">",
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">",
        "<meta http-equiv=\"Content-Security-Policy\" content=\"" + POLICY + "\">",
        "<title>" + HtmlText.markup(model.get("title")) + "</title>",
        "<style>",
        HtmlSheet.of(model),
        "</style>",
        "</head>",
        "<body>"));
    lines.addAll(band("header", model.get("header"), theme));
    lines.addAll(List.of("<main>", HtmlBlocks.of(HtmlText.list(model.get("blocks")), theme), "</main>"));
    lines.addAll(band("footer", model.get("footer"), theme));
    lines.addAll(List.of("</body>", "</html>", ""));
    return String.join("\n", lines);
  }
}
