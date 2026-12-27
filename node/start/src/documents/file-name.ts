const LONGEST_NAME = 100;
/** The signs that a name of a file may not hold on one system or another, and the control signs. */
// biome-ignore lint/suspicious/noControlCharactersInRegex: a title may hold them, and a name of a file must not.
const FORBIDDEN_SIGNS = /[\u0000-\u001f\u007f"*/:;<>?\\|]/g;
/** What encodeURIComponent leaves as it is, though RFC 8187 does not allow it in a header. */
const SIGNS_LEFT_OUT = /['()!*]/g;
const OUTER_SPACES = /^ +| +$/g;
const HEXADECIMAL = 16;

const percentOf = (sign: string): string => `%${sign.charCodeAt(0).toString(HEXADECIMAL).toUpperCase()}`;

/**
 * The header Content-Disposition of a document that a caller saves as a file, named by the title of the document. A
 * title is text of the item, so only encoded signs of it reach the header, as RFC 8187 writes them.
 */
export function dispositionOf(title: string, extension: string): string {
  const plain = `attachment; filename="document.${extension}"`;
  const name = [...title.toWellFormed()]
    .slice(0, LONGEST_NAME)
    .join("")
    .replace(FORBIDDEN_SIGNS, " ")
    .replace(OUTER_SPACES, "");
  return name === ""
    ? plain
    : `${plain}; filename*=UTF-8''${encodeURIComponent(name).replace(SIGNS_LEFT_OUT, percentOf)}.${extension}`;
}
