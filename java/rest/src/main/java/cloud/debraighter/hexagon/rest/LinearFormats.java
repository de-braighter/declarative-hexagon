package cloud.debraighter.hexagon.rest;

import com.networknt.schema.Format;
import com.networknt.schema.JsonMetaSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.networknt.schema.format.EmailFormat;
import java.util.List;

/**
 * The formats of networknt 1.5.9 whose checks take time that grows with the square of a text, or recurse once per sign
 * of it until the stack overflows, each replaced by a scan that judges every text alike in time that grows with the
 * text. The patterns stay here as the descriptions that a problem names, and the shared cases of conformance/http
 * hold the answers of both.
 */
final class LinearFormats {
  private static final String PATTERN = "format";

  private LinearFormats() {}

  /** A factory of schemas of 2020-12 whose formats are networknt's, but for these. */
  static JsonSchemaFactory schemaFactory() {
    JsonMetaSchema formats = JsonMetaSchema.builder(JsonMetaSchema.getV202012()).formats(all()).build();
    return JsonSchemaFactory.builder(JsonSchemaFactory.getInstance(VersionFlag.V202012)).metaSchema(formats).build();
  }

  static List<Format> all() {
    return List.of(
        new ScannedFormat("style", PATTERN, "\\s*(.+?):\\s*([^;]+);?", Styles::isStyle),
        new ScannedFormat("utc-millisec", PATTERN, "^[0-9]+(\\.?[0-9]+)?$", Pointers::isUtcMillisecond),
        new ScannedFormat("hostname", "format.hostname", Pointers.HOSTNAME, Pointers::isHostname),
        new ScannedFormat("json-pointer", "format.json-pointer", Pointers.JSON_POINTER, Pointers::isJsonPointer),
        new ScannedFormat("relative-json-pointer", "format.relative-json-pointer", Pointers.RELATIVE_JSON_POINTER,
            Pointers::isRelativeJsonPointer),
        new ScannedFormat("uri-template", "format.uri-template", UriTemplates.PATTERN, UriTemplates::isUriTemplate),
        new ScannedFormat("color", PATTERN, Colors.PATTERN, Colors::isColor),
        new EmailFormat(new EmailAddresses()));
  }
}
