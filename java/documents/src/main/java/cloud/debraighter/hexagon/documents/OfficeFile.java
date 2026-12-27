package cloud.debraighter.hexagon.documents;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A file of Word or Excel: parts of XML and pictures in one archive, with the types and the relationships by which an
 * office program finds each part. The same parts give the same bytes, whenever and wherever they are written.
 */
final class OfficeFile {
  static final String DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
  static final String RELATIONSHIPS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
  private static final String PACKAGE = "http://schemas.openxmlformats.org/package/2006";
  private static final String DOCUMENT_TYPE = "application/vnd.openxmlformats-officedocument.";
  /** The earliest time that an archive can hold. */
  private static final LocalDateTime NO_TIME = LocalDateTime.of(1980, 1, 1, 0, 0);
  private static final Map<String, String> PICTURE_TYPES = Map.of("png", "image/png", "jpg", "image/jpeg");

  private final Map<String, byte[]> parts = new LinkedHashMap<>();
  private final List<String> overrides = new ArrayList<>();
  private final Map<String, String> pictureNames = new LinkedHashMap<>();
  /** The folder of the parts of the program, such as {@code word}. */
  private final String folder;

  OfficeFile(String folder) {
    this.folder = folder;
  }

  /** The relationships of one part: each gets the next id. */
  static final class Links {
    private final StringBuilder links = new StringBuilder();
    private int count;

    /** The id of a new relationship. @param kind the last word of its type, such as {@code image} */
    String add(String kind, String target) {
      return addOfType(RELATIONSHIPS + "/" + kind, target);
    }

    private String addOfType(String type, String target) {
      String id = "rId" + ++count;
      links.append("<Relationship Id=\"").append(id).append("\" Type=\"").append(type).append("\" Target=\"").append(target).append("\"/>");
      return id;
    }
  }

  /** @param type the end of the content type, such as {@code wordprocessingml.styles} */
  void part(String name, String type, String xml) {
    put(folder + "/" + name, DECLARATION + xml);
    overrides.add("<Override PartName=\"/" + folder + "/" + name + "\" ContentType=\"" + DOCUMENT_TYPE + type + "+xml\"/>");
  }

  /** The relationships of a part, which lie beside it. A part without one needs no such file. */
  void links(String name, Links links) {
    if (links.count == 0) return;
    int slash = name.lastIndexOf('/') + 1;
    put(folder + "/" + name.substring(0, slash) + "_rels/" + name.substring(slash) + ".rels", relationships(links));
  }

  /** The name of a picture below the folder. The same picture lies in the file once. */
  String picture(Map<String, Object> image) {
    String extension = HtmlText.chosen(PICTURE_TYPES, image.get("type"), "the type of a picture").equals("image/png") ? "png" : "jpg";
    String data = HtmlBlocks.bytes(image.get("data"));
    return pictureNames.computeIfAbsent(extension + " " + data, given -> {
      String name = "media/image" + (pictureNames.size() + 1) + "." + extension;
      parts.put(folder + "/" + name, java.util.Base64.getDecoder().decode(data));
      return name;
    });
  }

  private void put(String name, String xml) {
    parts.put(name, xml.getBytes(StandardCharsets.UTF_8));
  }

  private static String relationships(Links links) {
    return DECLARATION + "<Relationships xmlns=\"" + PACKAGE + "/relationships\">" + links.links + "</Relationships>";
  }

  /** The archive. @param main the part that the program opens first */
  byte[] bytes(String main, Object title) {
    Links links = new Links();
    links.add("officeDocument", folder + "/" + main);
    links.addOfType(PACKAGE + "/relationships/metadata/core-properties", "docProps/core.xml");
    Map<String, byte[]> all = new LinkedHashMap<>();
    all.put("[Content_Types].xml", types().getBytes(StandardCharsets.UTF_8));
    all.put("_rels/.rels", relationships(links).getBytes(StandardCharsets.UTF_8));
    put("docProps/core.xml", DECLARATION + "<cp:coreProperties xmlns:cp=\"" + PACKAGE + "/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
        + "<dc:title>" + OfficeText.markup(HtmlText.text(title)) + "</dc:title><dc:creator>Declarative Hexagon</dc:creator></cp:coreProperties>");
    all.putAll(parts);
    return archive(all);
  }

  private String types() {
    return DECLARATION + "<Types xmlns=\"" + PACKAGE + "/content-types\">"
        + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"png\" ContentType=\"image/png\"/>"
        + "<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" + String.join("", overrides)
        + "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/></Types>";
  }

  private static byte[] archive(Map<String, byte[]> parts) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream archive = new ZipOutputStream(bytes)) {
      for (Map.Entry<String, byte[]> part : parts.entrySet()) {
        ZipEntry entry = new ZipEntry(part.getKey());
        entry.setTimeLocal(NO_TIME);
        archive.putNextEntry(entry);
        archive.write(part.getValue());
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e); // an array in memory takes every byte
    }
    return bytes.toByteArray();
  }
}
