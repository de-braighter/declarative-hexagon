// One sheet per heading of level 1, each with a name that Excel takes.
import { type Block, BlockKind, type DocumentModel } from "@de-braighter/hexagon-documents";
import { plainTextOf } from "../measures.ts";

const LONGEST_NAME = 31;
/** A name that Excel keeps for itself. */
const KEPT_NAME = "history";
const NAME_WITHOUT_SIGNS = "Document";
const FORBIDDEN_SIGNS = /[[\]:*?/\\]/g;
const FIRST_NUMBER = 2;

const isMainHeading = (block: Block): boolean => block.kind === BlockKind.heading && block.level === 1;

/** The blocks of each sheet: a heading of level 1 starts a sheet, once its sheet holds one. */
export function sheetsOf(blocks: readonly Block[]): Block[][] {
  const sheets: Block[][] = [];
  let current: Block[] = [];
  sheets.push(current);
  for (const block of blocks) {
    if (isMainHeading(block) && current.some(isMainHeading)) {
      current = [];
      sheets.push(current);
    }
    current.push(block);
  }
  return sheets;
}

/** Whole characters only, so that no sign of two code units is cut in two. */
function shortNameOf(base: string, end: string): string {
  let kept = "";
  for (const sign of base) {
    if (kept.length + sign.length + end.length > LONGEST_NAME) {
      break;
    }
    kept += sign;
  }
  return kept.trimEnd() + end;
}

function baseNameOf(blocks: readonly Block[], title: string): string {
  const head = blocks.find(isMainHeading);
  const text = head?.kind === BlockKind.heading ? plainTextOf(head.runs) : title;
  // An apostrophe breaks the reference of a head that repeats on each page.
  return text.replace(FORBIDDEN_SIGNS, " ").replaceAll("'", "’").trim() || NAME_WITHOUT_SIGNS;
}

function freeNameOf(base: string, used: ReadonlySet<string>, number: number): string {
  const name = shortNameOf(base, ` ${number}`);
  return used.has(name.toLowerCase()) ? freeNameOf(base, used, number + 1) : name;
}

/** The names of the sheets, in their order. Excel tells no two names apart by their case. */
export function sheetNamesOf(sheets: readonly Block[][], document: DocumentModel): string[] {
  const used = new Set<string>([KEPT_NAME]);
  const nameOf = (blocks: readonly Block[]): string => {
    const base = baseNameOf(blocks, document.title);
    const whole = shortNameOf(base, "");
    const name = used.has(whole.toLowerCase()) ? freeNameOf(base, used, FIRST_NUMBER) : whole;
    used.add(name.toLowerCase());
    return name;
  };
  return sheets.map(nameOf);
}
