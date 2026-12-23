// The neutral document model: the only thing a renderer sees.
// It knows no definition, no expression and no output format. schema/document-model.schema.json
// describes it.

export type Value = string | number | boolean | Date | undefined;

export const Format = {
  text: "text",
  number: "number",
  int: "int",
  money: "money",
  percent: "percent",
  date: "date",
} as const;
export type Format = (typeof Format)[keyof typeof Format];

export const Align = { left: "left", center: "center", right: "right" } as const;
export type Align = (typeof Align)[keyof typeof Align];

/** What a run stands for in a header or a footer, where the renderer puts its own page field. */
export const PageMark = { current: "current", total: "total" } as const;
export type PageMark = (typeof PageMark)[keyof typeof PageMark];

export const ImageType = { png: "png", jpg: "jpg" } as const;
export type ImageType = (typeof ImageType)[keyof typeof ImageType];

export const PageSize = { A4: "A4", LETTER: "LETTER" } as const;
export type PageSize = (typeof PageSize)[keyof typeof PageSize];

export const BlockKind = {
  heading: "heading",
  paragraph: "paragraph",
  image: "image",
  row: "row",
  list: "list",
  fields: "fields",
  table: "table",
  pagebreak: "pagebreak",
} as const;
export type BlockKind = (typeof BlockKind)[keyof typeof BlockKind];

export type Run = { text: string; bold?: boolean; italic?: boolean; page?: PageMark };

/**
 * `data` holds the bytes of the file, so the model needs no file system. Width and height are
 * pixels.
 */
export type Image = { data: Uint8Array; type: ImageType; width: number; height: number };

/** The parts of a formula: literal text, or a reference to a column of the same row. */
export type Formula = readonly (string | { col: number })[];

/**
 * `sum` marks a total that is the sum of its column, so a sheet may compute it. A total without
 * it is a value of the data.
 */
export type Cell = { value: Value; format: Format; formula?: Formula; sum?: true };

export type Column = { label: string; numeric: boolean; weight: number };

/** One of the blocks that stand side by side in a row; the shares of a row add up to 1. */
export type RowCell = { share: number; blocks: Block[] };

export type Field = { label: string; cell: Cell };

export type Heading = {
  kind: typeof BlockKind.heading;
  level: number;
  runs: Run[];
  align?: Align;
};
export type Paragraph = { kind: typeof BlockKind.paragraph; runs: Run[]; align?: Align };
/** `mm` is the width at which the image is shown. */
export type Picture = { kind: typeof BlockKind.image; image: Image; mm: number; align?: Align };
export type Row = { kind: typeof BlockKind.row; cells: RowCell[] };
export type List = { kind: typeof BlockKind.list; ordered: boolean; items: Run[][] };
export type Fields = { kind: typeof BlockKind.fields; rows: Field[] };
export type Table = {
  kind: typeof BlockKind.table;
  columns: Column[];
  rows: Cell[][];
  totals?: (Cell | undefined)[];
  totalLabel: string;
};
export type PageBreak = { kind: typeof BlockKind.pagebreak };
export type Block = Heading | Paragraph | Picture | Row | List | Fields | Table | PageBreak;

/** The margins are millimetres. */
export type Margin = { top: number; right: number; bottom: number; left: number };
export type Page = { size: PageSize; landscape: boolean; margin: Margin };

/**
 * `group` and `decimal` are the signs between thousands and before decimals. Where a theme names
 * them, every runtime shows the same number; where it does not, the locale data of the runtime
 * decides, and two runtimes may differ.
 */
export type Theme = {
  font: string;
  size: number;
  color: string;
  locale: string;
  currency: string;
  total: string;
  group?: string;
  decimal?: string;
};

/** What stands on the first page and on every other one. */
export type Band = { first: Block[]; rest: Block[] };

export type DocumentModel = {
  title: string;
  theme: Theme;
  page: Page;
  header: Band;
  footer: Band;
  blocks: Block[];
};
