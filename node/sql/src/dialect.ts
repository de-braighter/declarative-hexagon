import { SchemaType } from "@de-braighter/hexagon-core";

/**
 * The SQL of PostgreSQL as the Java build writes it (Dialect.POSTGRESQL). How PostgreSQL sorts and what it takes
 * for a small letter depends on how it was installed, so both are named: texts sort by their code, and a search
 * knows the letters of every language.
 */
const TEXT = 'varchar collate "C"';
const BY_CODE = ' collate "C"';
const EVERY_LANGUAGE = ' collate "und-x-icu"';

/** PostgreSQL cuts off a longer name, without a word. Java counts the name in its chars, UTF-16 code units. */
const LONGEST_NAME = 63;

/** The column of each type of the contract. A list or an object is kept as its JSON text. */
const COLUMN_BY_TYPE: ReadonlyMap<string, string> = new Map([
  [SchemaType.string, TEXT],
  [SchemaType.array, TEXT],
  [SchemaType.object, TEXT],
  [SchemaType.integer, "bigint"],
  [SchemaType.number, "numeric"],
  [SchemaType.boolean, "boolean"],
]);

/** The column that holds a type of the contract. */
export const columnTypeOf = (type: string): string => {
  const column = COLUMN_BY_TYPE.get(type);
  if (column === undefined) {
    throw new Error(`A column cannot hold the type '${type}'`);
  }
  return column;
};

/** A text column in the order of the codes of its letters. */
export const byCodeOf = (column: string): string => `${column}${BY_CODE}`;

/** Items without a value come first upwards and last downwards. */
export const sortedOf = (column: string, type: string, isDescending: boolean): string =>
  `${column}${type === SchemaType.string ? BY_CODE : ""}${isDescending ? " desc nulls last" : " nulls first"}`;

export const lowerOf = (text: string): string => `lower(${text}${EVERY_LANGUAGE})`;

export const isFittingName = (name: string): boolean => name.length <= LONGEST_NAME;

/** Names cannot be bound as parameters, so only plain identifiers are accepted. */
export const quotedOf = (name: string): string => {
  if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(name)) {
    throw new Error(`'${name}' is not a valid table or column name`);
  }
  return `"${name}"`;
};
