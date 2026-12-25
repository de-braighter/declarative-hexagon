import { isObject, type Json, membersOf } from "@de-braighter/hexagon-core";
import type { Drawing, ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";

/** A value that a word puts in, such as {item}. */
const PUT_IN = /\{([a-z]+)\}/g;

/**
 * The words for the page's English words, as ui.yaml names them, or these themselves. The schema of ui.yaml names
 * every word that there is, and a member of the wrong form is left out, since the schema names it already.
 */
export const ownWordOf = (drawing: Drawing, english: string): string => {
  const own = memberAt(drawing.words, english);
  return typeof own === "string" ? own : english;
};

/** Puts the language and the words into the view, each only if ui.yaml names it. A word names only what it puts in. */
export const putWords = (view: ViewObject, differences: Json, problems: string[]): void => {
  const language = memberAt(differences, "language");
  if (typeof language === "string") {
    view.language = language;
  }
  const words = memberAt(differences, "words");
  if (!isObject(words)) {
    return;
  }
  const shown: Record<string, Json> = {};
  for (const [english, own] of membersOf(words)) {
    if (typeof own === "string") {
      problems.push(...strangeNamesOf(english, own).map((name) => strangeNameProblemOf(english, name)));
      // Defined, not set, so that no name such as __proto__ reaches the prototype.
      Object.defineProperty(shown, english, {
        value: own,
        enumerable: true,
        writable: true,
        configurable: true,
      });
    }
  }
  view.words = shown;
};

const putInOf = (text: string): Set<string> =>
  new Set([...text.matchAll(PUT_IN)].map((found) => found[1] ?? ""));

const strangeNamesOf = (english: string, own: string): readonly string[] => {
  const known = putInOf(english);
  return [...putInOf(own)].filter((name) => !known.has(name));
};

const strangeNameProblemOf = (english: string, name: string): string =>
  `ui: words: '${english}' names {${name}}, which the page does not put in`;
