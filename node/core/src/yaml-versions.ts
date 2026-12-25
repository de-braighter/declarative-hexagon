import { CST, type Document, isAlias, Lexer, visit } from "yaml";

/** The line breaks of YAML 1.1 beyond ASCII, which YAML 1.2 reads as signs of a text. */
const LINE_BREAKS_BEYOND_ASCII = /[\u0085\u2028\u2029]/;

/** Whether a line of the text breaks at a sign that YAML 1.1 and 1.2 read apart. */
export const breaksBeyondAscii = (text: string): boolean => LINE_BREAKS_BEYOND_ASCII.test(text);

/** The tokens around the nodes of a document, which neither start its content nor end it. */
const AROUND: ReadonlySet<string> = new Set([
  "doc-mode",
  "directive-line",
  "newline",
  "space",
  "comment",
  "byte-order-mark",
]);

/**
 * Whether the first document names a type by a tag, the plain ! included. The tokens are read, not the nodes:
 * the reader of YAML 1.2 resolves a plain ! on a collection to a tag of its own, and refuses !<!>, where SnakeYAML
 * reads both as !, so only the written tag says the same in both builds.
 */
export const holdsTags = (text: string): boolean => {
  let isStarted = false;
  for (const token of new Lexer().lex(text)) {
    const type = CST.tokenType(token);
    if (type === "tag") {
      return true;
    }
    if (type === "doc-end" || (type === "doc-start" && isStarted)) {
      return false;
    }
    isStarted ||= type !== null && !AROUND.has(type);
  }
  return false;
};

/** Whether a key of the document is an alias, which Jackson cannot read as a name. */
export const holdsAliasKeys = (document: Document): boolean => {
  let isFound = false;
  visit(document, {
    Pair: (_key, pair) => {
      isFound = isAlias(pair.key);
      return isFound ? visit.BREAK : undefined;
    },
  });
  return isFound;
};
