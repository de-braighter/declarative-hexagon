package cloud.debraighter.hexagon.documents;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * What a file of Word or Excel shows, part by part, without the ids by which its parts find one another. It reads a file
 * as node/documents-office/test/parts.ts does, so the digests of the shared cases compare.
 */
final class OfficeParts {
  private static final int PICTURE_DIGITS = 12;

  final Map<String, byte[]> files = new LinkedHashMap<>();

  OfficeParts(byte[] archive) throws IOException {
    try (ZipInputStream entries = new ZipInputStream(new ByteArrayInputStream(archive))) {
      for (ZipEntry entry = entries.getNextEntry(); entry != null; entry = entries.getNextEntry()) files.put(entry.getName(), entries.readAllBytes());
    }
  }

  static String digest(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e); // every Java has it
    }
  }

  private String text(String name) {
    return new String(files.getOrDefault(name, new byte[0]), StandardCharsets.UTF_8);
  }

  private static String first(String text, String pattern, int group) {
    Matcher matcher = Pattern.compile(pattern, Pattern.DOTALL).matcher(text);
    return matcher.find() ? matcher.group(group) : "";
  }

  /** The path that a part names as the target of a relationship, by its id. */
  private String target(String name, String id) {
    int slash = name.lastIndexOf('/') + 1;
    String link = first(text(name.substring(0, slash) + "_rels/" + name.substring(slash) + ".rels"), "<Relationship [^>]*Id=\"" + id + "\"[^>]*>", 0);
    return java.nio.file.Path.of(name).resolveSibling(first(link, "Target=\"([^\"]*)\"", 1)).normalize().toString();
  }


  private static String replaced(String text, String pattern, Function<MatchResult, String> by) {
    return Pattern.compile(pattern, Pattern.DOTALL).matcher(text).replaceAll(match -> Matcher.quoteReplacement(by.apply(match)));
  }

  /** A picture is named by its bytes. */
  private String withPictures(String name, String xml) {
    return replaced(xml, "r:embed=\"([^\"]*)\"", match -> "picture=\"" + digest(files.get(target(name, match.group(1)))).substring(0, PICTURE_DIGITS) + "\"");
  }

  private static String content(String xml, String tag) {
    return first(xml, "<" + tag + "(?: [^>]*)?>(.*)</" + tag + ">", 1);
  }

  /** The number of a list says of which kind it is, and which list of the file. */
  private String withLists(String xml, List<String> met) {
    String numbering = text("word/numbering.xml");
    return replaced(xml, "<w:numId w:val=\"(\\d+)\"/>", match -> {
      String number = match.group(1);
      if (!met.contains(number)) met.add(number);
      String entry = "<w:num w:numId=\"" + number + "\"><w:abstractNumId w:val=\"(\\d+)\"/>(.*?)</w:num>";
      String level = first(numbering, "w:abstractNumId=\"" + first(numbering, entry, 1) + "\".*?(<w:numFmt.*?)</w:lvl>", 1);
      return "<list number=\"" + (met.indexOf(number) + 1) + "\">" + first(numbering, entry, 2) + level + "</list>";
    });
  }

  private String wordPart(String name, String tag, List<String> met) {
    return withLists(withPictures(name, content(text(name), tag)), met).replaceAll("<wp:docPr id=\"\\d+\"", "<wp:docPr");
  }

  private String band(String kind, String page, List<String> met) {
    String id = first(text("word/document.xml"), "<w:" + kind + "Reference w:type=\"" + page + "\" r:id=\"([^\"]*)\"/>", 1);
    return wordPart(target("word/document.xml", id), kind.equals("header") ? "w:hdr" : "w:ftr", met);
  }

  Map<String, String> ofWord() {
    List<String> met = new ArrayList<>();
    String styles = text("word/styles.xml");
    Map<String, String> parts = new LinkedHashMap<>();
    parts.put("body", wordPart("word/document.xml", "w:body", met).replaceAll("<w:(header|footer)Reference [^>]*>", ""));
    parts.put("firstHeader", band("header", "first", met));
    parts.put("otherHeader", band("header", "default", met));
    parts.put("firstFooter", band("footer", "first", met));
    parts.put("otherFooter", band("footer", "default", met));
    parts.put("styles", first(styles, "<w:docDefaults>.*</w:docDefaults>", 0) + Stream.of("Heading1", "Heading2", "Heading3", "ListParagraph")
        .map(id -> first(styles, "<w:style [^>]*w:styleId=\"" + id + "\".*?</w:style>", 0)).collect(Collectors.joining()));
    return parts;
  }

  Map<String, String> ofExcel() {
    String workbook = text("xl/workbook.xml");
    String styles = text("xl/styles.xml");
    Map<String, String> parts = new LinkedHashMap<>();
    parts.put("names", Pattern.compile("<sheet [^>]*name=\"([^\"]*)\"").matcher(workbook).results().map(match -> match.group(1)).collect(Collectors.joining("\n")));
    parts.put("definedNames", content(workbook, "definedNames"));
    parts.put("texts", content(text("xl/sharedStrings.xml"), "sst"));
    parts.put("formats", content(styles, "numFmts"));
    parts.put("fonts", content(styles, "fonts"));
    parts.put("fills", content(styles, "fills"));
    parts.put("borders", content(styles, "borders"));
    parts.put("looks", content(styles, "cellXfs"));
    List<String> ids = Pattern.compile("<sheet [^>]*r:id=\"([^\"]*)\"").matcher(workbook).results().map(match -> match.group(1)).toList();
    for (int index = 0; index < ids.size(); index++) parts.put("sheet" + (index + 1), sheet(target("xl/workbook.xml", ids.get(index))));
    return parts;
  }

  /** A sheet with its drawing in place of the reference to it. */
  private String sheet(String name) {
    return replaced(content(text(name), "worksheet"), "<drawing r:id=\"([^\"]*)\"/>", match -> {
      String drawing = target(name, match.group(1));
      return withPictures(drawing, content(text(drawing), "xdr:wsDr"));
    });
  }
}
