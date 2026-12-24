// A text too tall for one row of Excel, in pieces that each fit one.
import type { Run } from "@de-braighter/hexagon-documents";
import { plainTextOf } from "../measures.ts";
import type { Span } from "./columns.ts";
import { type Drawing, fitsOneRow } from "./sheet.ts";

/** A word, or the white space between two; a word of more than 100 signs is cut. */
const WORDS = /\s+|\S{1,100}/gu;

/** `text` is what the last piece holds, and `source` the run that its last word came from. */
type Cutting = { pieces: Run[][]; text: string; source: Run | undefined };

type Fits = (text: string) => boolean;

/** A word too tall for one row on its own, in parts of whole signs that each fit one. */
function partsOfWord(word: string, fits: Fits): string[] {
  if (fits(word)) {
    return [word];
  }
  const parts = [""];
  for (const sign of word) {
    const last = parts.at(-1) ?? "";
    if (last === "" || fits(last + sign)) {
      parts[parts.length - 1] = last + sign;
    } else {
      parts.push(sign);
    }
  }
  return parts;
}

function addWord(cutting: Cutting, run: Run, word: string, fits: Fits): void {
  // A piece without a word is never closed, or a word that fits no row would be cut off for ever.
  if (cutting.text !== "" && !fits(cutting.text + word)) {
    cutting.pieces.push([]);
    cutting.text = "";
    cutting.source = undefined;
  }
  cutting.text += word;
  const piece = cutting.pieces.at(-1) ?? [];
  const last = piece.at(-1);
  if (cutting.source === run && last) {
    last.text += word;
  } else {
    piece.push({ ...run, text: word });
  }
  cutting.source = run;
}

/** The runs in pieces that each fit one row; a piece ends behind a word. */
export function piecesOf(drawing: Drawing, runs: Run[], span: Span, size: number): Run[][] {
  const fits: Fits = (text) => fitsOneRow(drawing, text, span, size);
  if (fits(plainTextOf(runs))) {
    return [runs];
  }
  const cutting: Cutting = { pieces: [[]], text: "", source: undefined };
  for (const run of runs) {
    for (const [word] of run.text.matchAll(WORDS)) {
      for (const part of partsOfWord(word, fits)) {
        addWord(cutting, run, part, fits);
      }
    }
  }
  return cutting.pieces;
}
