// How a value enters a part of the file, and the names that its XML is written under.

export const DECLARATION = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>';
export const MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
export const RELATIONSHIPS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

const MARKUP: Readonly<Record<string, string>> = {
  "&": "&amp;",
  "<": "&lt;",
  ">": "&gt;",
  '"': "&quot;",
  "'": "&apos;",
};
/** The signs with a meaning in XML, and those that XML does not allow or advises against. */
// biome-ignore lint/suspicious/noControlCharactersInRegex: a sign that XML does not allow would damage the file
const SPECIAL_SIGNS = /[&<>"'\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F\uFFFE\uFFFF]/g;

/** A text as the content of an element or the value of an attribute. A sign that XML does not allow is left out. */
export const markupOf = (text: string): string =>
  text.toWellFormed().replace(SPECIAL_SIGNS, (sign) => MARKUP[sign] ?? "");

/** A program that reads XML leaves out white space at an end of a text unless it is told to keep it. */
export function textXmlOf(text: string): string {
  const keepsSpace = text.includes("\n") || text.trim() !== text;
  return `<t${keepsSpace ? ' xml:space="preserve"' : ""}>${markupOf(text)}</t>`;
}
