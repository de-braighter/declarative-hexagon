import { isList, isObject, type JsonObject, type Resource, withMember } from "@de-braighter/hexagon-core";
import { judgeOfSchema, type SchemaMistake } from "@de-braighter/hexagon-schemas";
import { type ChangeState, rowsTextOf } from "./change-state.ts";
import type { Query } from "./connections.ts";
import { quotedOf } from "./dialect.ts";
import { itemOfRow, type Row } from "./values.ts";

/** Without these an item is not what the contract promises. Rows that break another limit are only reported. */
const NEEDED: ReadonlySet<string> = new Set(["required", "enum", "const", "type"]);
const ROWS_AT_ONCE = 500;
const CURSOR = '"__hexagon_rows"';

/** How many rows break each mistake, by its words, sorted as a TreeMap of Java holds them. */
interface Counts {
  readonly needed: Map<string, number>;
  readonly inside: Map<string, number>;
  readonly others: Map<string, number>;
}

/** Counts each mistake of one row once. */
const countMistakes = (counts: Counts, mistakes: readonly SchemaMistake[]): void => {
  const told = new Set<string>();
  for (const mistake of mistakes) {
    // Which entry of a list it is differs from row to row.
    const words = mistake.message.replace(/(?<=\/)\d+(?=[/:])/g, "*");
    if (!told.has(words)) {
      told.add(words);
      const kind = countsOf(counts, mistake);
      kind.set(words, (kind.get(words) ?? 0) + 1);
    }
  }
};

/** Reads every item of the resource once and compares it with the contract, as the Java build's Change.checkRows does. */
export const checkRows = async (change: ChangeState, resource: Resource): Promise<void> => {
  const judge = judgeOfSchema(resource.schema);
  const counts: Counts = { needed: new Map(), inside: new Map(), others: new Map() };
  const countRow = (row: Row): void => countMistakes(counts, judge(itemOf(resource, row)));
  await eachRow(change.statements.query, resource.table, countRow);
  const where = (words: string, count: number): string =>
    `${resource.path}: ${rowsTextOf(count)} in the database: ${words}`;
  for (const [words, count] of sortedOf(counts.others)) {
    change.says(where(words, count));
  }
  for (const [words, count] of sortedOf(counts.needed)) {
    change.problems.push(
      `${where(words, count)}. An entry of the migrations can fill what is missing and replace values`,
    );
  }
  for (const [words, count] of sortedOf(counts.inside)) {
    change.problems.push(
      `${where(words, count)}. No entry of the migrations reaches inside a list or an object. Change these items with the contract from before`,
    );
  }
};

const countsOf = (counts: Counts, mistake: SchemaMistake): Map<string, number> => {
  if (!NEEDED.has(mistake.keyword)) {
    return counts.others;
  }
  return mistake.depth > 1 ? counts.inside : counts.needed;
};

const sortedOf = (counts: ReadonlyMap<string, number>): readonly (readonly [string, number])[] =>
  [...counts].sort(([one], [other]) => (one < other ? -1 : Number(one > other)));

/** Reads the rows a few at a time, so that a large table does not fill the memory. */
const eachRow = async (query: Query, table: string, judge: (row: Row) => void): Promise<void> => {
  await query(`declare ${CURSOR} no scroll cursor for select * from ${quotedOf(table)}`);
  try {
    for (let rows = await fetchOf(query); rows.length > 0; rows = await fetchOf(query)) {
      rows.forEach(judge);
    }
  } finally {
    await query(`close ${CURSOR}`);
  }
};

const fetchOf = (query: Query): Promise<readonly Row[]> => query(`fetch ${ROWS_AT_ONCE} from ${CURSOR}`);

/** An empty column of a property that has to be there says null, if the contract allows that. */
const itemOf = (resource: Resource, row: Row): JsonObject => {
  let item = itemOfRow(resource, row);
  const required = resource.schema.required;
  for (const name of isList(required) ? required : []) {
    const property = typeof name === "string" ? resource.properties.get(name) : undefined;
    const types = isObject(property) ? property.type : undefined;
    if (typeof name === "string" && !(name in item) && isList(types) && types.includes("null")) {
      item = withMember(item, name, null);
    }
  }
  return item;
};
