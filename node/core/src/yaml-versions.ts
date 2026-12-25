import { type Document, isAlias, visit } from "yaml";

/** The line breaks of YAML 1.1 beyond ASCII, which YAML 1.2 reads as signs of a text. */
const LINE_BREAKS_BEYOND_ASCII = /[\u0085\u2028\u2029]/;

/** Whether a line of the text breaks at a sign that YAML 1.1 and 1.2 read apart. */
export const breaksBeyondAscii = (text: string): boolean => LINE_BREAKS_BEYOND_ASCII.test(text);

/** Whether a node of the document names its type by a tag other than the plain `!`. */
export const holdsTags = (document: Document): boolean => {
  let isFound = false;
  const look = (_key: unknown, node: { readonly tag?: string }): symbol | undefined => {
    if (node.tag !== undefined && node.tag !== "!") {
      isFound = true;
      return visit.BREAK;
    }
    return undefined;
  };
  visit(document, { Scalar: look, Map: look, Seq: look });
  return isFound;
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
