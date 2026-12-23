// The page of a document: its paper, its direction and its margins.
import { allowOnly } from "./context.ts";
import { PageSize, type Margin, type Page } from "./model.ts";
import { isRecord, type Entries } from "./record.ts";

/** Width and height of the paper in mm. */
const PAPER: Record<PageSize, readonly [number, number]> = {
  [PageSize.A4]: [210, 297],
  [PageSize.LETTER]: [215.9, 279.4],
};
const DEFAULT_MARGIN = 20;
const PAGE_KEYS = ["size", "landscape", "margin"];
/** One margin for all sides, two for top and bottom and for the sides, or four. */
const COUNTS_OF_MARGINS = [1, 2, 4];
const SIZES: readonly unknown[] = Object.values(PageSize);
const isPageSize = (value: unknown): value is PageSize => SIZES.includes(value);
const isAMargin = (value: unknown): value is number => typeof value === "number" && value >= 0;

function marginOf(given: unknown): Margin {
  const sides: unknown[] = [given].flat();
  if (!COUNTS_OF_MARGINS.includes(sides.length) || !sides.every(isAMargin)) {
    throw new Error(
      "margin: one number, [top/bottom, left/right] or [top, right, bottom, left] in mm",
    );
  }
  const [top = DEFAULT_MARGIN, right = top, bottom = top, left = right] = sides;
  return { top, right, bottom, left };
}

/** What a theme or a document says of the page. No value and null say nothing. */
function givenOf(page: unknown): Entries {
  if (page === undefined || page === null) {
    return {};
  }
  if (!isRecord(page)) {
    throw new Error("expected {size, landscape, margin}");
  }
  return page;
}

/** The page of the document, whose own values replace those of the theme. */
export function pageOf(theme: Entries, own: Entries): Page {
  const ofTheme = givenOf(theme.page);
  const given: Entries = {
    size: PageSize.A4,
    margin: DEFAULT_MARGIN,
    ...ofTheme,
    ...givenOf(own.page),
  };
  allowOnly(given, PAGE_KEYS, "page");
  if (!isPageSize(given.size)) {
    throw new Error(`size "${String(given.size)}" is unknown, allowed: ${SIZES.join(", ")}`);
  }
  const margin = marginOf(given.margin);
  const landscape = given.landscape === true;
  const [short, long] = PAPER[given.size];
  const [width, height] = landscape ? [long, short] : [short, long];
  if (margin.left + margin.right >= width || margin.top + margin.bottom >= height) {
    throw new Error("margin: the margins leave no room on the page");
  }
  return { size: given.size, landscape, margin };
}
