import {
  isList,
  isObject,
  isSameJson,
  type Json,
  type JsonObject,
  memberOf,
} from "@de-braighter/hexagon-core";
import { namesOf, placeAt, valueInPlace } from "./node-text.ts";
import { COUNTS, type Count } from "./schema-counts.ts";
import { isDecimalMember, pathAt, pathOfItem, typeNameOf } from "./schema-words.ts";

/**
 * The mistakes of a value against a JSON Schema, worded as networknt's validator 1.5.9 words them, which the Java
 * build uses. It knows only the keywords that `schema/ui.schema.json` uses, and stops at any other, so that a
 * change of the schema cannot pass by unjudged.
 */
export const mistakesOf = (root: JsonObject, value: Json, isDecimal: boolean): readonly string[] => {
  const mistakes: string[] = [];
  judge({ root, mistakes }, root, { value, isDecimal }, "$");
  return mistakes;
};

/** A value with what its holder knows of it: whether the file writes it as a decimal. */
interface Judged {
  readonly value: Json;
  readonly isDecimal: boolean;
}

/** The member of an object or an element of a list, as a judged value. */
const judgedAt = (holder: Json, key: string): Judged => ({
  value: valueInPlace(placeAt(holder, key)) ?? null,
  isDecimal: isDecimalMember(holder, key),
});

interface Judging {
  readonly root: JsonObject;
  readonly mistakes: string[];
}

/** What a schema says beside what it demands, which no value can break. */
const ANNOTATIONS = new Set(["$schema", "$id", "title", "description", "$defs"]);

type Keyword = (judging: Judging, schema: JsonObject, judged: Judged, path: string) => void;

const judge = (judging: Judging, schema: Json | undefined, judged: Judged, path: string): void => {
  if (!isObject(schema)) {
    throw new Error(`The schema of the page holds ${JSON.stringify(schema)} where a schema belongs`);
  }
  for (const name of namesOf(schema)) {
    const keyword = KEYWORDS.get(name);
    if (keyword !== undefined) {
      keyword(judging, schema, judged, path);
    } else if (!ANNOTATIONS.has(name)) {
      throw new Error(`The schema of the page uses ${name}, which this build cannot judge yet`);
    }
  }
};

const judgeReference: Keyword = (judging, schema, { value, isDecimal }, path) => {
  const reference = String(memberOf(schema, "$ref"));
  const target = reference.slice("#/".length).split("/").reduce<Json | undefined>(memberOf, judging.root);
  judge(judging, target, { value, isDecimal }, path);
};

const judgeType: Keyword = (judging, schema, { value, isDecimal }, path) => {
  const expected = String(memberOf(schema, "type"));
  const found = typeNameOf(value, isDecimal);
  // An integer is a number too, and a number without a fraction, such as 2.0, an integer.
  const isKept =
    found === "integer" ? expected === "number" : expected === "integer" && Number.isInteger(value);
  if (found !== expected && !isKept) {
    judging.mistakes.push(`${path}: ${found} found, ${expected} expected`);
  }
};

const judgeProperties: Keyword = (judging, schema, { value }, path) => {
  if (!isObject(value)) {
    return;
  }
  const properties = memberOf(schema, "properties");
  for (const name of namesOf(properties)) {
    if (valueInPlace(placeAt(value, name)) !== undefined) {
      judge(judging, memberOf(properties, name), judgedAt(value, name), pathAt(path, name));
    }
  }
};

const judgeAdditional: Keyword = (judging, schema, { value }, path) => {
  if (!isObject(value)) {
    return;
  }
  const known = new Set(namesOf(memberOf(schema, "properties")));
  const additional = memberOf(schema, "additionalProperties");
  // networknt skips a name that starts with #, which it takes for a context item.
  for (const name of namesOf(value).filter((one) => !known.has(one) && !one.startsWith("#"))) {
    if (additional === false) {
      judging.mistakes.push(
        `${path}: property '${name}' is not defined in the schema and the schema does not allow additional properties`,
      );
    } else if (additional !== true) {
      judge(judging, additional, judgedAt(value, name), pathAt(path, name));
    }
  }
};

const judgePropertyNames: Keyword = (judging, schema, { value }, path) => {
  for (const name of isObject(value) ? namesOf(value) : []) {
    const inner = pathAt(path, name);
    const mistakes: string[] = [];
    judge(
      { root: judging.root, mistakes },
      memberOf(schema, "propertyNames"),
      { value: name, isDecimal: false },
      inner,
    );
    for (const mistake of mistakes) {
      const words = mistake.startsWith(inner) ? mistake.slice(inner.length).replace(/^:\s*/, "") : mistake;
      judging.mistakes.push(`${path}: property '${name}' name is not valid: ${words}`);
    }
  }
};

const judgeItems: Keyword = (judging, schema, { value }, path) => {
  for (const position of (isList(value) ? value : []).keys()) {
    judge(judging, memberOf(schema, "items"), judgedAt(value, String(position)), pathOfItem(path, position));
  }
};

const judgeMinItems: Keyword = (judging, schema, { value }, path) => {
  const least = Number(memberOf(schema, "minItems"));
  if (isList(value) && value.length < least) {
    judging.mistakes.push(`${path}: must have at least ${least} items but found ${value.length}`);
  }
};

/** networknt walks whatever the value holds, so the values of an object count as its items too. */
const judgeUniqueItems: Keyword = (judging, schema, { value }, path) => {
  if (memberOf(schema, "uniqueItems") !== true) {
    return;
  }
  const keys = isList(value) ? [...value.keys()].map(String) : namesOf(value);
  const items = keys.map((key) => judgedAt(value, key));
  const isRepeated = items.some((item, position) => items.slice(0, position).some(isSameItem(item)));
  if (isRepeated) {
    judging.mistakes.push(`${path}: must have only unique items in the array`);
  }
};

/** Jackson's nodes are equal only of one kind, so 1.0 differs from 1. */
const isSameItem =
  (item: Judged) =>
  (earlier: Judged): boolean =>
    earlier.isDecimal === item.isDecimal && isSameJson(earlier.value, item.value);

const judgeMinLength: Keyword = (judging, schema, { value }, path) => {
  const least = Number(memberOf(schema, "minLength"));
  // Java counts code points, so a lone half of a surrogate pair counts as one.
  if (typeof value === "string" && [...value].length < least) {
    judging.mistakes.push(`${path}: must be at least ${least} characters long`);
  }
};

const judgePattern: Keyword = (judging, schema, { value }, path) => {
  const pattern = String(memberOf(schema, "pattern"));
  if (typeof value === "string" && !new RegExp(pattern, "u").test(value)) {
    judging.mistakes.push(`${path}: does not match the regex pattern ${pattern}`);
  }
};

const judgeDependentRequired: Keyword = (judging, schema, { value }, path) => {
  const dependencies = memberOf(schema, "dependentRequired");
  for (const name of isObject(value) ? namesOf(value) : []) {
    const needed = memberOf(dependencies, name);
    for (const field of isList(needed) ? needed.map(String) : []) {
      if (valueInPlace(placeAt(value, field)) === undefined) {
        judging.mistakes.push(
          `${path}: has a missing property '${field}' which is dependent required because '${name}' is present`,
        );
      }
    }
  }
};

const keywordOf =
  (count: Count): Keyword =>
  (judging, schema, { value }, path) =>
    count(judging.mistakes, schema, value, path);

const KEYWORDS: ReadonlyMap<string, Keyword> = new Map([
  ...COUNTS.map(([name, count]): [string, Keyword] => [name, keywordOf(count)]),
  ["$ref", judgeReference],
  ["type", judgeType],
  ["properties", judgeProperties],
  ["additionalProperties", judgeAdditional],
  ["propertyNames", judgePropertyNames],
  ["items", judgeItems],
  ["minItems", judgeMinItems],
  ["uniqueItems", judgeUniqueItems],
  ["minLength", judgeMinLength],
  ["pattern", judgePattern],
  ["dependentRequired", judgeDependentRequired],
]);
