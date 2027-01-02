// Pictures that a person adds to an item. They go over a canvas: a browser can then make them smaller, and what a camera
// has written beside them stays behind, such as the place where somebody stood.

const LONGEST_SIDE = 2048;
const QUALITY = 0.85;
const JPEG = "image/jpeg";
/** What every browser can draw. No other file is ever shown, and one with markup in it least of all. */
const DRAWN = [JPEG, "image/png", "image/webp"];
/** A drawing or a picture of the screen stays as it is up to this size, since its lines would suffer. */
const LARGE_PNG = 1_000_000;

export const isPicture = (type) => DRAWN.includes(type);

/** The picture in a file, or undefined where this browser can draw none. */
const pictureIn = async (file) => {
  if (!isPicture(file.type)) return undefined;
  try {
    return await createImageBitmap(file, { imageOrientation: "from-image" });
  } catch {
    return undefined;
  }
};

const canvasOf = (picture) => {
  const share = Math.min(1, LONGEST_SIDE / Math.max(picture.width, picture.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(picture.width * share));
  canvas.height = Math.max(1, Math.round(picture.height * share));
  const brush = canvas.getContext("2d");
  // What is transparent would become black.
  brush.fillStyle = "white";
  brush.fillRect(0, 0, canvas.width, canvas.height);
  brush.drawImage(picture, 0, 0, canvas.width, canvas.height);
  return canvas;
};

/**
 * What to keep of a file: a smaller picture, or the file as it is.
 * @param types the types that the application takes
 */
export const keptOf = async (file, types) => {
  const isSmallDrawing = file.type === "image/png" && file.size <= LARGE_PNG;
  const picture = isSmallDrawing && types.includes(file.type) ? undefined : await pictureIn(file);
  if (picture === undefined) return file;
  const type = types.includes(JPEG) ? JPEG : file.type;
  const content = await new Promise((done) => canvasOf(picture).toBlob(done, type, QUALITY));
  // A browser that cannot write the type writes another one.
  if (content === null || content.type !== type) return file;
  const name = type === file.type ? file.name : `${file.name.replace(/\.\w+$/, "")}.jpg`;
  return new File([content], name, { type });
};
