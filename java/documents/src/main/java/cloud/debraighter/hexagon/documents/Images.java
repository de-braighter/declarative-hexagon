package cloud.debraighter.hexagon.documents;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the kind and the size of a PNG or JPEG from its own header bytes. */
final class Images {
  private static final int PNG = 0x89504e47;
  private static final int JPEG = 0xffd8;
  private static final int PNG_HEADER = 24;
  private static final int PNG_WIDTH_AT = 16;
  private static final int PNG_HEIGHT_AT = 20;
  private static final int FIRST_FRAME_MARKER = 0xc0;
  private static final int LAST_FRAME_MARKER = 0xcf;
  /** Tables and an extension that lie in the range of the frame markers and hold no size. */
  private static final List<Integer> SIZELESS_MARKERS = List.of(0xc4, 0xc8, 0xcc);
  private static final int SEGMENT_HEAD = 9;
  private static final int FRAME_HEIGHT_AT = 5;
  private static final int FRAME_WIDTH_AT = 7;

  private Images() {}

  static Map<String, Object> read(byte[] bytes, String name) {
    ByteBuffer view = ByteBuffer.wrap(bytes);
    if (bytes.length > PNG_HEADER && view.getInt(0) == PNG) return image("png", view.getInt(PNG_WIDTH_AT) & 0xffffffffL, view.getInt(PNG_HEIGHT_AT) & 0xffffffffL, bytes);
    if (bytes.length > 4 && (view.getShort(0) & 0xffff) == JPEG) {
      for (int at = 2; at + SEGMENT_HEAD < bytes.length; at += 2 + (view.getShort(at + 2) & 0xffff)) {
        int marker = bytes[at + 1] & 0xff;
        if (marker >= FIRST_FRAME_MARKER && marker <= LAST_FRAME_MARKER && !SIZELESS_MARKERS.contains(marker)) {
          return image("jpg", view.getShort(at + FRAME_WIDTH_AT) & 0xffff, view.getShort(at + FRAME_HEIGHT_AT) & 0xffff, bytes);
        }
      }
    }
    throw new IllegalArgumentException(name + ": only PNG and JPEG");
  }

  private static Map<String, Object> image(String type, long width, long height, byte[] bytes) {
    Map<String, Object> image = new LinkedHashMap<>();
    image.put("type", type);
    image.put("width", (double) width);
    image.put("height", (double) height);
    image.put("data", Base64.getEncoder().encodeToString(bytes));
    return image;
  }
}
