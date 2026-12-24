import type { SchemaTypes } from "./contract.ts";
import { type Data, documentOf, mappingIn } from "./document.ts";
import { InvalidRule, require } from "./invalid.ts";
import { type SchemaWalk, shapeOf } from "./schema-shape.ts";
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
function typeAt(root: Root, pointer: string, references: Set<string>, walk: SchemaWalk): Type {
  require(!references.has(pointer), `recursive schema reference '${pointer}'`);
  references.add(pointer);
  try {
    require(pointer === "" || pointer.startsWith("/"), "expected a JSON pointer");
    let selected: Data = root;
    for (const escaped of pointer === "" ? [] : pointer.slice(1).split("/")) {
      selected = stepOf(selected, escaped);
    }
    return shapeOf(mappingIn(selected, pointer), walk);
  } finally {
    references.delete(pointer);
  }
}

/** The type of a pointer of the document, read by a walk of its own. */
function typeOfPointer(root: Root, pointer: string): Type {
  const references = new Set<string>();
  const walk: SchemaWalk = { typeAt: (next) => typeAt(root, next, references, walk), nesting: 0, parts: 0 };
  return typeAt(root, pointer, references, walk);
}

/** The type of one schema that no document holds, as Java's RuleTypes reads the schema of an output property. */
export function shapeAloneOf(schema: ReadonlyMap<string, Data>): Type {
  const root: Root = new Map();
  const references = new Set<string>();
  const walk: SchemaWalk = { typeAt: (next) => typeAt(root, next, references, walk), nesting: 0, parts: 0 };
  return shapeOf(schema, walk);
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
  const rootOfName = (name: string): Root => {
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
      return typeOfPointer(rootOfName(name), reference.slice(marker + 1));
    } catch (failure) {
      // Java wraps only its refusals, so any other failure stays what it is.
      if (!(failure instanceof InvalidRule)) {
        throw failure;
      }
      throw new InvalidRule(`schema reference '${reference}': ${failure.message}`);
    }
  };
}
