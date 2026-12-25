import { type Document, visit } from "yaml";

const aliasesByDocument = new WeakMap<Document, boolean>();

/** Whether the document holds an alias anywhere, which makes the Java build read it node by node. */
export const hasAliases = (document: Document): boolean => {
  const known = aliasesByDocument.get(document);
  if (known !== undefined) {
    return known;
  }
  let isFound = false;
  visit(document, {
    Alias: () => {
      isFound = true;
      return visit.BREAK;
    },
  });
  aliasesByDocument.set(document, isFound);
  return isFound;
};
