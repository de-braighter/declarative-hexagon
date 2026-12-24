import { type Evidence, readDecision, withEvidence } from "./archive.ts";
import type { ArchiveFiles } from "./archive-files.ts";
import { exactTextOf } from "./exact-values.ts";
import { Operation } from "./expression.ts";
import { require } from "./invalid.ts";
import { fieldOf } from "./operations.ts";
import { booleanOf, type RecordValue, type Value } from "./value.ts";
import { runVersioned, selectorOf } from "./versioned-plan.ts";
import { loadVersioned } from "./versioned-rules.ts";

/** An archived decision reproduced, as Java's VersionedReplay.Replay holds it. */
export interface Replay {
  readonly release: string;
  readonly result: RecordValue;
  readonly allowed: boolean;
  readonly projected: ReadonlyMap<string, Value>;
}

const ROOT_PATH = "$";
const PATH_FORM = /^[^.]+(\.[^.]+)*$/;

function segmentsOf(path: string): readonly string[] {
  if (path === ROOT_PATH) {
    return [];
  }
  require(PATH_FORM.test(path), `invalid result path '${path}'`);
  return path.split(".");
}

/** The value at a result path, as Java's RuleOutput.select reads it; the root is `$`. */
export function selectedOf(result: Value, path: string): Value {
  return segmentsOf(path).reduce((selected, segment) => fieldOf(Operation.field, selected, segment), result);
}

function reproduced(evidence: Evidence): Replay {
  const release = loadVersioned(evidence.documents);
  require(release.release === evidence.release, "Archived release does not match the policy fingerprint");
  const actual = runVersioned(selectorOf(release, evidence.selector), evidence.facts);
  require(exactTextOf(actual) ===
    exactTextOf(evidence.result), "Archived decision did not reproduce its original result");
  const result = withEvidence(actual, evidence.id);
  const allowed = evidence.allow === null || booleanOf(selectedOf(result, evidence.allow));
  const projected = new Map<string, Value>();
  if (allowed) {
    for (const [property, path] of evidence.store) {
      projected.set(property, selectedOf(result, path));
    }
  }
  return { release: release.release, result, allowed, projected };
}

/** Reproduces an archived decision; with trusted releases, only one of them (ARCHIVE.md A6). */
export function replayDecision(files: ArchiveFiles, id: string, trusted?: ReadonlySet<string>): Replay {
  const evidence = readDecision(files, id);
  require(trusted === undefined ||
    trusted.has(evidence.release), `Archived release is not trusted: ${evidence.release}`);
  return reproduced(evidence);
}
