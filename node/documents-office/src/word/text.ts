// The text of a paragraph in Word.
import type { Run } from "@de-braighter/hexagon-documents";
import { PageMark } from "@de-braighter/hexagon-documents";
import { type IRunOptions, PageNumber, TextRun } from "docx";

/** The look of a run; Word reads a member that is absent as "as the style says". */
export type Look = IRunOptions;

/** One run per line, since Word breaks a line by a mark of its own, not by a sign. */
export const textRunsOf = (text: string, look: Look = {}): TextRun[] =>
  text.split("\n").map((line, index) => new TextRun({ ...look, text: line, ...(index > 0 && { break: 1 }) }));

function lookOf(run: Run, look: Look | undefined): Look {
  return {
    ...look,
    ...(run.bold !== undefined && { bold: run.bold }),
    ...(run.italic !== undefined && { italics: run.italic }),
  };
}

function pageFieldOf(mark: PageMark, look: Look): TextRun {
  const field = mark === PageMark.current ? PageNumber.CURRENT : PageNumber.TOTAL_PAGES;
  return new TextRun({ ...look, children: [field] });
}

export function runsOf(runs: readonly Run[], look?: Look): TextRun[] {
  const written = (run: Run): TextRun[] =>
    run.page ? [pageFieldOf(run.page, lookOf(run, look))] : textRunsOf(run.text, lookOf(run, look));
  return runs.flatMap(written);
}
