import { readFileSync } from "node:fs";
import {
  type ApplicationFile,
  isList,
  isObject,
  type Json,
  type JsonObject,
  MIGRATIONS,
  membersOf,
  Unreadable,
  yamlOf,
} from "@de-braighter/hexagon-core";
import { jsonOfText } from "@de-braighter/hexagon-flow";
import { judgeOfSchema, PathStyle } from "@de-braighter/hexagon-rest";
import { nodeTextOf, sha256Of } from "./fingerprint.ts";
import { type Place, placeOf } from "./migration-place.ts";
import { asTextOf, type Fill, fillOf } from "./migration-values.ts";

/**
 * One entry of the migrations, as the Java build's Migrations.Entry holds it. Each verb keeps the order of the file.
 * @param fingerprint what the entry says, so that a later change is noticed
 * @param words the text that the fingerprint is taken of, which the database keeps for an older version
 */
export interface Entry {
  readonly name: string;
  readonly rename: readonly (readonly [Place, string])[];
  readonly fill: readonly Fill[];
  readonly values: readonly (readonly [Place, ReadonlyMap<string, string>])[];
  readonly drop: readonly Place[];
  readonly keep: readonly Place[];
  readonly fingerprint: string;
  readonly words: string;
}

/** The entries of a file of migrations, and what is wrong with its form. */
export interface Migrations {
  readonly entries: readonly Entry[];
  readonly problems: readonly string[];
}

const SCHEMA_FILE = new URL("../../../schema/migrations.schema.json", import.meta.url);

/** The form of a file of migrations, as the repository declares it for every build. */
const judgeOfFile = judgeOfSchema(schemaOf(), PathStyle.legacy);

function schemaOf(): JsonObject {
  const schema = jsonOfText(readFileSync(SCHEMA_FILE, "utf8"));
  if (!isObject(schema)) {
    throw new Error("The schema of migrations is an object");
  }
  return schema;
}

/** @param file or undefined if nothing has happened */
export const migrationsOf = (file: ApplicationFile | undefined): Migrations => {
  if (file === undefined) {
    return { entries: [], problems: [] };
  }
  let tree: Json;
  try {
    tree = yamlOf(file, MIGRATIONS);
  } catch (error) {
    if (error instanceof Unreadable) {
      return { entries: [], problems: [`migrations: ${error.message}`] };
    }
    throw error;
  }
  if (tree === null) {
    return { entries: [], problems: [] };
  }
  const problems = [...new Set(judgeOfFile(tree).map((mistake) => `migrations: ${mistake.message}`))].sort();
  // What has a wrong form cannot be understood, but the other entries can.
  const members = isObject(tree) ? membersOf(tree) : [];
  const entries = members.flatMap(([name, says]) => (isObject(says) ? [entryOf(name, says)] : []));
  return { entries, problems };
};

const entryOf = (name: string, says: JsonObject): Entry => {
  const words = nodeTextOf(says, undefined, "");
  return {
    name,
    rename: membersAt(says, "rename").map(([place, value]) => [placeOf(place), asTextOf(value)] as const),
    fill: fillsOf(says),
    values: membersAt(says, "values").map(([place, texts]) => [placeOf(place), textsOf(texts)] as const),
    drop: placesAt(says, "drop"),
    keep: placesAt(says, "keep"),
    fingerprint: sha256Of(words),
    words,
  };
};

const membersAt = (says: JsonObject, verb: string): readonly (readonly [string, Json])[] => {
  const members = says[verb];
  return isObject(members) ? membersOf(members) : [];
};

const fillsOf = (says: JsonObject): readonly Fill[] => {
  const fills = says.fill;
  return isObject(fills)
    ? membersOf(fills).map(([place, value]) => fillOf(placeOf(place), fills, place, value))
    : [];
};

const textsOf = (texts: Json): ReadonlyMap<string, string> =>
  new Map(isObject(texts) ? membersOf(texts).map(([old, now]) => [old, asTextOf(now)] as const) : []);

const placesAt = (says: JsonObject, verb: string): readonly Place[] => {
  const names = says[verb];
  return isList(names) ? names.map((name) => placeOf(asTextOf(name))) : [];
};

/**
 * An entry that the database keeps the words of, as this build reads them, or undefined if it cannot: if the words
 * are not those of the fingerprint, or say what this build does not know, such as a verb of a later build.
 */
export const recordedEntryOf = (
  name: string,
  fingerprint: string,
  words: string | undefined,
): Entry | undefined => {
  if (words === undefined || sha256Of(words) !== fingerprint) {
    return undefined;
  }
  let says: Json;
  try {
    says = jsonOfText(words);
  } catch {
    return undefined;
  }
  if (!isObject(says) || judgeOfFile({ [name]: says }).length > 0) {
    return undefined;
  }
  // The words stay those that ran, whatever this build would write of them.
  return { ...entryOf(name, says), fingerprint, words };
};
