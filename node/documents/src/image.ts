// Reads a PNG or a JPEG with its size in pixels from its own header bytes.
// It needs no file system, so a browser can call it.
import { ImageType, type Image } from "./model.ts";

/** The first bytes of each kind of file, and how many bytes its header needs at least. */
const PNG_SIGNATURE = 0x89504e47;
const PNG_HEADER_LENGTH = 24;
const PNG_WIDTH_AT = 16;
const PNG_HEIGHT_AT = 20;
const JPEG_SIGNATURE = 0xffd8;
const JPEG_HEADER_LENGTH = 4;
/**
 * A segment of a JPEG: two bytes of marker, two of length, then for a frame one of precision,
 * height and width.
 */
const SEGMENT_MARKER_LENGTH = 2;
const SEGMENT_LENGTH_AT = 2;
const FRAME_HEIGHT_AT = 5;
const FRAME_WIDTH_AT = 7;
const FRAME_LENGTH = 9;
/** The markers of a frame, and among them tables and an extension that hold no size. */
const FIRST_FRAME_MARKER = 0xc0;
const LAST_FRAME_MARKER = 0xcf;
const SIZELESS_MARKERS = [0xc4, 0xc8, 0xcc];

const isAFrame = (marker: number): boolean =>
  marker >= FIRST_FRAME_MARKER && marker <= LAST_FRAME_MARKER && !SIZELESS_MARKERS.includes(marker);

/** The size that the first frame of a JPEG names, or undefined where the bytes hold no frame. */
function sizeOfJpeg(
  data: Uint8Array,
  view: DataView,
): { width: number; height: number } | undefined {
  let offset = SEGMENT_MARKER_LENGTH;
  while (offset + FRAME_LENGTH < data.length) {
    if (isAFrame(view.getUint8(offset + 1))) {
      return {
        width: view.getUint16(offset + FRAME_WIDTH_AT),
        height: view.getUint16(offset + FRAME_HEIGHT_AT),
      };
    }
    offset += SEGMENT_MARKER_LENGTH + view.getUint16(offset + SEGMENT_LENGTH_AT);
  }
  return undefined;
}

/**
 * @param name stands in the message when the bytes are neither PNG nor JPEG
 * @throws Error for any other bytes
 */
export function readImage(bytes: Uint8Array, name = "image"): Image {
  const data = new Uint8Array(bytes);
  const view = new DataView(data.buffer);
  if (data.length > PNG_HEADER_LENGTH && view.getUint32(0) === PNG_SIGNATURE) {
    const width = view.getUint32(PNG_WIDTH_AT);
    return { data, type: ImageType.png, width, height: view.getUint32(PNG_HEIGHT_AT) };
  }
  const size =
    data.length > JPEG_HEADER_LENGTH && view.getUint16(0) === JPEG_SIGNATURE
      ? sizeOfJpeg(data, view)
      : undefined;
  if (size === undefined) {
    throw new Error(`${name}: only PNG and JPEG`);
  }
  return { data, type: ImageType.jpg, ...size };
}
