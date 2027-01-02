const LONGEST_NAME = 100;
/** The signs that a name of a file may not hold on one system or another, and the control signs. */
// biome-ignore lint/suspicious/noControlCharactersInRegex: a title may hold them, and a name of a file must not.
const FORBIDDEN_SIGNS = /[\u0000-\u001f\u007f"*/:;<>?\\|]/g;
/** What encodeURIComponent leaves as it is, though RFC 8187 does not allow it in a header. */
const SIGNS_LEFT_OUT = /['()!*]/g;
const OUTER_SPACES = /^ +| +$/g;
const HEXADECIMAL = 16;

const percentOf = (sign: string): string => `%${sign.charCodeAt(0).toString(HEXADECIMAL).toUpperCase()}`;

/** A name that every system takes, or an empty one. */
const safeNameOf = (title: string): string =>
  [...title.toWellFormed()]
    .slice(0, LONGEST_NAME)
    .join("")
    .replace(FORBIDDEN_SIGNS, " ")
    .replace(OUTER_SPACES, "");

const encodedOf = (name: string): string => encodeURIComponent(name).replace(SIGNS_LEFT_OUT, percentOf);

/**
 * The header Content-Disposition of a document that a caller saves as a file, named by the title of the document. A
 * title is text of the item, so only encoded signs of it reach the header, as RFC 8187 writes them.
 */
export function dispositionOf(title: string, extension: string): string {
  const plain = `attachment; filename="document.${extension}"`;
  const name = safeNameOf(title);
  return name === "" ? plain : `${plain}; filename*=UTF-8''${encodedOf(name)}.${extension}`;
}

/** The same for a file that somebody has uploaded, under the name that it came with. */
export function fileDispositionOf(written: string): string {
  const name = safeNameOf(written);
  return name === "" ? "attachment" : `attachment; filename*=UTF-8''${encodedOf(name)}`;
}
