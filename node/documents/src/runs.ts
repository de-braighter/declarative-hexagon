// The runs of a line of text: its words with their look, and the values filled in.
import { closedLengthOf, shownValueOf } from "./cells.ts";
import type { Context } from "./context.ts";
import type { Scope } from "./expression.ts";
import { PageMark, type Run } from "./model.ts";

/** Splits a line into its placeholders, its marks of a look and the words between them. */
const PARTS = /(\{[^}]*\}|\*\*|\*)/;
/** Past the last closing bracket a line holds no placeholder, only marks of a look and words. */
const LOOK_PARTS = /(\*\*|\*)/;
const BOLD = "**";
const ITALIC = "*";
/**
 * The marks of a header or a footer. They are no paths: only written just so do they stand for the
 * page.
 */
const PAGE_MARK_BY_PART: ReadonlyMap<string, PageMark> = new Map([
  ["{page}", PageMark.current],
  ["{pages}", PageMark.total],
]);

type Look = { bold: boolean; italic: boolean };

const isPlaceholder = (part: string): boolean => part.startsWith("{") && part.endsWith("}");

/** A look names only what is set, so a plain run holds its text alone. */
const lookOf = (look: Look): Pick<Run, "bold" | "italic"> => ({
  ...(look.bold && { bold: true }),
  ...(look.italic && { italic: true }),
});

const haveOneLook = (left: Run, right: Run): boolean =>
  !left.page && !right.page && left.bold === right.bold && left.italic === right.italic;

/** Neighbours of one look are one run, so the model does not show where a value was filled in. */
function append(runs: Run[], run: Run): void {
  const last = runs.at(-1);
  if (last && haveOneLook(last, run)) {
    last.text += run.text;
  } else {
    runs.push(run);
  }
}

function runOf(part: string, look: Look, scope: Scope, context: Context): Run {
  const page = context.band ? PAGE_MARK_BY_PART.get(part) : undefined;
  if (page) {
    return { text: "", page, ...lookOf(look) };
  }
  const text = isPlaceholder(part) ? shownValueOf(part.slice(1, -1), scope, context) : part;
  return { text, ...lookOf(look) };
}

function wordsAndMarksOf(text: string): string[] {
  const closedLength = closedLengthOf(text);
  return [...text.slice(0, closedLength).split(PARTS), ...text.slice(closedLength).split(LOOK_PARTS)];
}

/** The look is read before a value is filled in, so data never becomes markup. */
export function runsOf(text: string, scope: Scope, context: Context): Run[] {
  const runs: Run[] = [];
  const look: Look = { bold: false, italic: false };
  for (const part of wordsAndMarksOf(text)) {
    if (part === BOLD) {
      look.bold = !look.bold;
    } else if (part === ITALIC) {
      look.italic = !look.italic;
    } else if (part !== "") {
      append(runs, runOf(part, look, scope, context));
    }
  }
  return runs;
}
