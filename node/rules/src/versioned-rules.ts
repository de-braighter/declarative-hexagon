import { compile } from "./compile.ts";
import { type Data, documentOf, mappingIn, textIn } from "./document.ts";
import { fingerprintOf } from "./fingerprint.ts";
import { require } from "./invalid.ts";
import type { Plan } from "./plan.ts";
import { isPredicate, ruleFingerprintOf } from "./rule-fingerprint.ts";
import { schemaTypesOf } from "./schemas.ts";

/** A release of a rule library whose pins were checked against its rules, as Java's VersionedRules loads it. */
export interface VersionedRules {
  readonly documents: ReadonlyMap<string, string>;
  readonly definitions: ReadonlyMap<string, Plan>;
  readonly pins: ReadonlyMap<string, string>;
  readonly release: string;
  readonly source: string;
}

const SCHEMA_PREFIX = "schema:";
const RULES = "rules";
const PINS = "pins";
const PIN_FORM = /^[0-9a-f]{64}$/;

function requiredDocument(documents: ReadonlyMap<string, string>, name: string): string {
  const text = documents.get(name);
  require(text !== undefined, `missing policy document '${name}'`);
  return text;
}

/** The schema documents by their names, each as its text; any other document than rules and pins is refused. */
interface Schemas {
  readonly texts: ReadonlyMap<string, string>;
  readonly data: ReadonlyMap<string, Data>;
}

/** Reads each schema document in document order and refuses a document of no allowed name, as Java does. */
function schemasOf(documents: ReadonlyMap<string, string>, allowed: ReadonlySet<string>): Schemas {
  const texts = new Map<string, string>();
  const data = new Map<string, Data>();
  for (const [name, text] of documents) {
    if (name.startsWith(SCHEMA_PREFIX)) {
      require(name.length > SCHEMA_PREFIX.length, "empty schema name");
      texts.set(name.slice(SCHEMA_PREFIX.length), text);
      data.set(name.slice(SCHEMA_PREFIX.length), documentOf(text));
    } else {
      require(allowed.has(name), `unknown policy document '${name}'`);
    }
  }
  return { texts, data };
}

const RELEASE_DOCUMENTS: ReadonlySet<string> = new Set([RULES, PINS]);
const CANDIDATE_DOCUMENTS: ReadonlySet<string> = new Set([RULES]);

function verifiedPin(
  name: string,
  pin: Data,
  source: ReadonlyMap<string, Data>,
  plans: ReadonlyMap<string, Plan>,
) {
  const expected = textIn(pin, "fingerprint");
  require(PIN_FORM.test(expected), `invalid version pin '${name}'`);
  const plan = plans.get(name);
  require(plan !== undefined, `missing pinned version '${name}'`);
  require(isPredicate(plan), `pinned version must return a Boolean: ${name}`);
  const actual = ruleFingerprintOf(mappingIn(source.get(name), name), plan);
  require(actual === expected, `changed pinned version '${name}'`);
  return actual;
}

function requirePredecessorPins(
  pins: ReadonlyMap<string, string>,
  predecessorPins: ReadonlyMap<string, string>,
) {
  for (const [name, expected] of predecessorPins) {
    require(pins.get(name) === expected, `missing or replaced predecessor pin '${name}'`);
  }
}

/** Loads a release from its documents and checks each pin, and each pin that a trusted predecessor retained. */
export function loadVersioned(
  documents: ReadonlyMap<string, string>,
  predecessorPins: ReadonlyMap<string, string> = new Map(),
): VersionedRules {
  const rulesText = requiredDocument(documents, RULES);
  const source = documentOf(rulesText);
  const trusted = documentOf(requiredDocument(documents, PINS));
  const schemas = schemasOf(documents, RELEASE_DOCUMENTS);
  const definitions = compile(rulesText, schemaTypesOf(schemas.texts));
  require(trusted.size > 0, "expected trusted version pins");
  const pins = new Map<string, string>();
  for (const [name, pin] of trusted) {
    pins.set(name, verifiedPin(name, pin, source, definitions));
  }
  requirePredecessorPins(pins, predecessorPins);
  const release = fingerprintOf(
    new Map<string, Data>([
      [RULES, source],
      [PINS, pins],
      ["schemas", schemas.data],
    ]),
  );
  return { documents, definitions, pins, release, source: fingerprintOf(source) };
}

/**
 * The candidate pins of the documents `rules` and `schema:<name>`: the fingerprint of each rule that returns a
 * boolean that is not nullable. Every schema document is read, referenced or not, as a load reads it.
 */
export function fingerprintsOf(documents: ReadonlyMap<string, string>): ReadonlyMap<string, string> {
  const rules = requiredDocument(documents, RULES);
  const source = documentOf(rules);
  const schemas = schemasOf(documents, CANDIDATE_DOCUMENTS);
  const candidates = new Map<string, string>();
  for (const [name, plan] of compile(rules, schemaTypesOf(schemas.texts))) {
    if (isPredicate(plan)) {
      candidates.set(name, ruleFingerprintOf(mappingIn(source.get(name), name), plan));
    }
  }
  return candidates;
}
