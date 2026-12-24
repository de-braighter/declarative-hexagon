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
function schemaTextsOf(documents: ReadonlyMap<string, string>): Map<string, string> {
  const texts = new Map<string, string>();
  for (const [name, text] of documents) {
    if (name.startsWith(SCHEMA_PREFIX)) {
      require(name.length > SCHEMA_PREFIX.length, "empty schema name");
      texts.set(name.slice(SCHEMA_PREFIX.length), text);
    } else {
      require(name === RULES || name === PINS, `unknown policy document '${name}'`);
    }
  }
  return texts;
}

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
  const schemaTexts = schemaTextsOf(documents);
  const schemaData = new Map<string, Data>([...schemaTexts].map(([name, text]) => [name, documentOf(text)]));
  const definitions = compile(rulesText, schemaTypesOf(schemaTexts));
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
      ["schemas", schemaData],
    ]),
  );
  return { documents, definitions, pins, release, source: fingerprintOf(source) };
}

/** The candidate pins of a rule document: the fingerprint of each rule that returns a boolean that is not nullable. */
export function fingerprintsOf(
  rules: string,
  schemaTexts: ReadonlyMap<string, string> = new Map(),
): ReadonlyMap<string, string> {
  const source = documentOf(rules);
  // Every schema document is read in the subset, referenced or not, as a load reads it.
  for (const text of schemaTexts.values()) {
    documentOf(text);
  }
  const candidates = new Map<string, string>();
  for (const [name, plan] of compile(rules, schemaTypesOf(schemaTexts))) {
    if (isPredicate(plan)) {
      candidates.set(name, ruleFingerprintOf(mappingIn(source.get(name), name), plan));
    }
  }
  return candidates;
}
