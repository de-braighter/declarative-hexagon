// The sheet of a page: the paper that a browser prints it on, and the look of each block. Every
// value of a theme that stands here is checked against a closed form, or quoted sign by sign.
import {
  type DocumentModel,
  GAP,
  headingScaleOf,
  hexColorOf,
  LABEL_COLOR,
  type Page,
  PageSize,
  RULE_COLOR,
  SMALL_COLOR,
  SMALL_SIZE,
  type Theme,
  WHITE,
} from "@de-braighter/hexagon-documents";
import { chosenOf, lengthOf, sheetTextOf } from "./escape.ts";

/** Width and height of each paper in millimetres, upright. */
const PAPER_MILLIMETRES = {
  [PageSize.A4]: { width: 210, height: 297 },
  [PageSize.LETTER]: { width: 215.9, height: 279.4 },
} as const;
const PAPER_NAMES = { [PageSize.A4]: "A4", [PageSize.LETTER]: "letter" } as const;
const PERCENT = 100;
const HEADING_LEVELS = [1, 2, 3, 4, 5, 6] as const;

function paperOf(page: Page): { name: string; width: number } {
  const paper = chosenOf(PAPER_MILLIMETRES, page.size, "the size of the page");
  return { name: PAPER_NAMES[page.size], width: page.landscape === true ? paper.height : paper.width };
}

const marginOf = (page: Page, side: keyof Page["margin"]): string =>
  lengthOf(page.margin[side], "mm", `the ${side} margin of the page`);

/** The paper for print, and on a screen a column as wide as the paper with its margins as padding. */
function pageRulesOf(page: Page): string {
  const paper = paperOf(page);
  const margins = `${marginOf(page, "top")} ${marginOf(page, "right")} ${marginOf(page, "bottom")} ${marginOf(page, "left")}`;
  return [
    `@page{size:${paper.name} ${page.landscape === true ? "landscape" : "portrait"};margin:${margins}}`,
    `body{box-sizing:border-box;max-width:${lengthOf(paper.width, "mm", "the width of the paper")};margin:0 auto;padding:${margins}}`,
    "@media print{body{max-width:none;padding:0}}",
  ].join("\n");
}

const headingRuleOf = (level: number): string =>
  `h${level}{font-size:${Math.round(headingScaleOf(level) * PERCENT)}%}`;

function blockRulesOf(theme: Theme): string {
  if (typeof theme.color !== "string") {
    throw new Error("the colour of the theme must be a text");
  }
  const color = hexColorOf(theme.color);
  const font = `${lengthOf(theme.size, "pt", "the size of the theme")}/1.3 ${sheetTextOf(theme.font)},sans-serif`;
  return [
    `body{font:${font};color:black;background:white;print-color-adjust:exact}`,
    `h1,h2,h3,h4,h5,h6{color:#${color};margin:10pt 0 6pt;break-after:avoid;overflow-wrap:anywhere}`,
    HEADING_LEVELS.map(headingRuleOf).join(""),
    // A line break of a text stays one; between two elements it would open an empty line.
    "h1,h2,h3,h4,h5,h6,p,li,th,td{white-space:pre-line}",
    "p{margin:0 0 8pt;overflow-wrap:anywhere}li{overflow-wrap:anywhere}img{height:auto;max-width:100%}",
    ".is-left{text-align:left}.is-center{text-align:center}.is-right{text-align:right}",
    `.row{display:flex;gap:${GAP}mm}.row>div{min-width:0}.page-break{break-after:page}`,
    `.band{font-size:${SMALL_SIZE}pt;color:#${SMALL_COLOR}}`,
    "header.band{margin-bottom:12pt}footer.band{margin-top:12pt}",
    "table{border-collapse:collapse;margin:2pt 0 12pt}th,td{padding:4pt;text-align:left;vertical-align:top}",
    `.fields th{font-weight:normal;color:#${LABEL_COLOR}}`,
    // A word longer than its column breaks, so that no column leaves the page; a number stays whole.
    ".fields th,.fields td,.data th,.data td{overflow-wrap:anywhere}",
    `.data{width:100%}.data tr{border-bottom:.5pt solid #${RULE_COLOR};break-inside:avoid}`,
    `.data thead th{background:#${color};color:#${WHITE};font-weight:bold}`,
    ".data .is-numeric{text-align:right;white-space:nowrap;overflow-wrap:normal}",
    `.data tfoot td{font-weight:bold;border-top:1pt solid #${color}}`,
  ].join("\n");
}

/** The whole sheet of a document. */
export const sheetOf = ({ page, theme }: DocumentModel): string =>
  `${pageRulesOf(page)}\n${blockRulesOf(theme)}`;
