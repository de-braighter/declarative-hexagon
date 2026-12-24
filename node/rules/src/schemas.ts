import type { SchemaTypes } from "./contract.ts";
import { type Data, documentOf, mappingIn } from "./document.ts";
import { InvalidRule, require } from "./invalid.ts";
import { shapeOf } from "./schema-shape.ts";
import type { Type } from "./type.ts";

const OPENAPI_VERSION = "3.1.";
const INDEX = /^(0|[1-9][0-9]*)$/;
const BAD_ESCAPE = /~(?![01])/;

type Root = ReadonlyMap<string, Data>;

function stepOf(selected: Data, escaped: string): Data {
  require(!BAD_ESCAPE.test(escaped), "invalid JSON pointer escape");
  const key = escaped.replaceAll("~1", "/").replaceAll("~0", "~");
  if (selected instanceof Map) {
    const value = selected.get(key);
    require(value !== undefined, `no schema field '${key}'`);
    return value;
  }
  require(Array.isArray(selected), `cannot read schema field '${key}'`);
  const index = INDEX.test(key) ? Number(key) : Number.NaN;
  const value = selected[index];
  require(value !== undefined, `invalid schema array index '${key}'`);
  return value;
}

/** The type at a JSON pointer of the document, refusing a reference that leads back to itself. */
function resolvedOf(root: Root, pointer: string, references: Set<string>): Type {
  require(!references.has(pointer), `recursive schema reference '${pointer}'`);
  references.add(pointer);
  try {
    require(pointer === "" || pointer.startsWith("/"), "expected a JSON pointer");
    let selected: Data = root;
    for (const escaped of pointer === "" ? [] : pointer.slice(1).split("/")) {
      selected = stepOf(selected, escaped);
    }
    return shapeOf(mappingIn(selected, pointer), (next) => resolvedOf(root, next, references));
  } finally {
    references.delete(pointer);
  }
}

function rootOf(source: string): Root {
  const root = documentOf(source);
  const version = root.get("openapi");
  require(typeof version === "string" &&
    version.startsWith(OPENAPI_VERSION), "expected an OpenAPI 3.1 document");
  return root;
}

/**
 * The schema references of OpenAPI documents, each given by its name and its text, such as `shop` for
 * `shop#/components/schemas/Article`. A document is read in the subset of YAML of a rule document, as
 * Java's RuleTypes reads it, when a reference first names it.
 */
export function schemaTypesOf(sourcesByName: ReadonlyMap<string, string>): SchemaTypes {
  const rootsByName = new Map<string, Root>();
  const rootNamed = (name: string): Root => {
    const known = rootsByName.get(name);
    if (known !== undefined) {
      return known;
    }
    const source = sourcesByName.get(name);
    require(source !== undefined, `unknown schema reference '${name}'`);
    const root = rootOf(source);
    rootsByName.set(name, root);
    return root;
  };
  return (reference) => {
    const marker = reference.indexOf("#");
    const name = reference.slice(0, marker);
    require(sourcesByName.has(name), `unknown schema reference '${reference}'`);
    try {
      return resolvedOf(rootNamed(name), reference.slice(marker + 1), new Set());
    } catch (failure) {
      const message = failure instanceof Error ? failure.message : String(failure);
      throw new InvalidRule(`schema reference '${reference}': ${message}`);
    }
  };
}
