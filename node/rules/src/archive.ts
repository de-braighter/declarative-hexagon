import { createHash } from "node:crypto";
import type { ArchiveFiles } from "./archive-files.ts";
import { exactTextOf, valueOfExactText } from "./exact-values.ts";
import { InvalidRule } from "./invalid.ts";
import type { RecordValue, Value } from "./value.ts";

/** A refusal of a read of the archive, which a replay answers before any refusal of its own. */
export class ArchiveRefusal extends InvalidRule {}

/** What a decision recorded, as Java's DecisionArchive.Evidence holds it. */
export interface Evidence {
  readonly id: string;
  readonly release: string;
  readonly documents: ReadonlyMap<string, string>;
  readonly selector: string;
  readonly facts: RecordValue;
  readonly result: Value;
  readonly inputs: ReadonlyMap<string, string>;
  readonly allow: string | null;
  readonly store: ReadonlyMap<string, string>;
}

export type Decision = Omit<Evidence, "id">;

const FORMAT = "hexagon-decision/1";
const RELEASES = "releases";
const DECISIONS = "decisions";
const IDENTIFIER = /^[0-9a-f]{64}$/;

const hashOf = (text: string): string => createHash("sha256").update(text, "utf8").digest("hex");

function refuse(message: string): never {
  throw new ArchiveRefusal(message);
}

export const isIdentifier = (name: string): boolean => IDENTIFIER.test(name);

export const documentIdOf = (documents: ReadonlyMap<string, string>): string =>
  hashOf(exactTextOf(documents));

function entryOf(decision: Decision, documentId: string): string {
  const entry = new Map<string, Value>([
    ["format", FORMAT],
    ["release", decision.release],
    ["documents", documentId],
    ["selector", decision.selector],
    ["facts", decision.facts],
    ["result", decision.result],
    ["inputs", decision.inputs],
    ["allow", decision.allow],
    ["store", decision.store],
  ]);
  return exactTextOf(entry);
}

type Encoded = { readonly sources: string; readonly entry: string; readonly id: string };

/** The two texts of a decision, refused where a read would refuse them, so no record is unreadable (ARCHIVE.md C1). */
function encodedOf(decision: Decision): Encoded {
  const sources = exactTextOf(decision.documents);
  const entry = entryOf(decision, hashOf(sources));
  const id = hashOf(entry);
  evidenceOf(id, recordIn(textOfEscapes(entry)), textOfEscapes(sources));
  return { sources, entry, id };
}

/** The evidence identifier of a decision, as a record would answer it, without writing. */
export const identifierOf = (decision: Decision): string => encodedOf(decision).id;

function textOf(files: ArchiveFiles, folder: string, id: string): string | null {
  try {
    return files.read(folder, id);
  } catch (failure) {
    return refuse(`Unreadable archive file ${folder}/${id}: ${failure}`);
  }
}

function readVerified(files: ArchiveFiles, folder: string, id: string): string {
  if (!isIdentifier(id)) {
    refuse("Invalid archive identifier");
  }
  const text = textOf(files, folder, id);
  if (text === null) {
    refuse(`Missing archive file ${folder}/${id}`);
  }
  if (hashOf(text) !== id) {
    refuse(`Archive content differs from its identifier: ${id}`);
  }
  return text;
}

/** As Java, a failure of the file system in a record, an error that carries its code, is one refusal (§5). */
function isCreated(files: ArchiveFiles, folder: string, id: string, text: string): boolean {
  try {
    return files.create(folder, id, text);
  } catch (failure) {
    if (!(failure instanceof Error && "code" in failure)) {
      throw failure;
    }
    return refuse("Could not preserve decision evidence");
  }
}

function save(files: ArchiveFiles, folder: string, text: string): string {
  const id = hashOf(text);
  if (!isCreated(files, folder, id, text)) {
    readVerified(files, folder, id);
  }
  return id;
}

/** Writes the release documents, then the decision; answers the evidence identifier (ARCHIVE.md A1, A2). */
export function recordDecision(files: ArchiveFiles, decision: Decision): string {
  const encoded = encodedOf(decision);
  save(files, RELEASES, encoded.sources);
  return save(files, DECISIONS, encoded.entry);
}

/** The identifiers of the archive's decisions, sorted (A5). */
export function decisionsOf(files: ArchiveFiles): readonly string[] {
  try {
    return files.names(DECISIONS).filter(isIdentifier).sort();
  } catch (failure) {
    return refuse(`Unreadable archive folder ${DECISIONS}: ${failure}`);
  }
}

function recordIn(value: Value | undefined): RecordValue {
  if (!(value instanceof Map)) {
    refuse("Expected an archive record");
  }
  return value;
}

function textIn(entry: RecordValue, property: string): string {
  const value = entry.get(property);
  if (typeof value !== "string") {
    refuse(`Missing archive property ${property}`);
  }
  return value;
}

function textsIn(value: Value | undefined): ReadonlyMap<string, string> {
  const texts = new Map<string, string>();
  for (const [name, item] of recordIn(value)) {
    texts.set(name, typeof item === "string" ? item : refuse(`Invalid archive value for ${name}`));
  }
  return texts;
}

function textOfEscapes(text: string): Value {
  try {
    return valueOfExactText(text);
  } catch (failure) {
    return failure instanceof InvalidRule
      ? refuse(failure.message)
      : refuse(`Unreadable archive data: ${failure}`);
  }
}

function allowIn(entry: RecordValue): string | null {
  const allow = entry.get("allow") ?? null;
  return allow === null || typeof allow === "string" ? allow : refuse("Invalid archive property allow");
}

function evidenceOf(id: string, entry: RecordValue, sources: Value): Evidence {
  const documents = textsIn(sources);
  return {
    id,
    release: textIn(entry, "release"),
    documents,
    selector: textIn(entry, "selector"),
    facts: recordIn(entry.get("facts")),
    result: entry.get("result") ?? null,
    inputs: textsIn(entry.get("inputs")),
    allow: allowIn(entry),
    store: textsIn(entry.get("store")),
  };
}

/** Reads and verifies a decision and its release documents (A3, A4). */
export function readDecision(files: ArchiveFiles, id: string): Evidence {
  const entry = recordIn(textOfEscapes(readVerified(files, DECISIONS, id)));
  if (entry.get("format") !== FORMAT) {
    refuse("Unsupported decision archive format");
  }
  const documentId = textIn(entry, "documents");
  return evidenceOf(id, entry, textOfEscapes(readVerified(files, RELEASES, documentId)));
}

/** The result with its evidence identifier as the member `evidence`, as a binding sees it. */
export function withEvidence(result: Value, id: string): RecordValue {
  if (!(result instanceof Map)) {
    throw new InvalidRule("Expected an archive record");
  }
  return new Map([...result, ["evidence", id]]);
}
