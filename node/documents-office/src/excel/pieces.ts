// A text too tall for one row of Excel, in pieces that each fit one.
import type { Run } from "@de-braighter/hexagon-documents";
import { plainTextOf } from "../measures.ts";
import type { Span } from "./columns.ts";
import { type Drawing, fitsOneRow } from "./sheet.ts";

/** A word, or the white space between two; a word of more than 100 signs is cut. */
const WORDS = /\s+|\S{1,100}/gu;

/** `text` is what the last piece holds, and `source` the run that its last word came from. */
type Cutting = { pieces: Run[][]; text: string; source: Run | undefined };

function addWord(cutting: Cutting, run: Run, word: string, fits: (text: string) => boolean): void {
  if (!fits(cutting.text + word)) {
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
  const fits = (text: string): boolean => fitsOneRow(drawing, text, span, size);
  if (fits(plainTextOf(runs))) {
    return [runs];
  }
  const cutting: Cutting = { pieces: [[]], text: "", source: undefined };
  for (const run of runs) {
    for (const [word] of run.text.matchAll(WORDS)) {
      addWord(cutting, run, word, fits);
    }
  }
  return cutting.pieces;
}
