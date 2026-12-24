import { createHash } from "node:crypto";
import {
  mkdirSync,
  mkdtempSync,
  readdirSync,
  readFileSync,
  rmSync,
  statSync,
  symlinkSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, relative, sep } from "node:path";
import {
  type ArchiveFiles,
  decisionsOf,
  directoryFiles,
  documentIdOf,
  InvalidRule,
  identifierOf,
  readDecision,
  recordDecision,
  replayDecision,
} from "../src/index.ts";
import { decisionOf, type Line, lineOf, plainOf, sortedTextOf } from "./archive-lines.ts";

/** A line whose answer differs from the one it states. */
export interface ArchiveDifference {
  readonly id: string;
  readonly label: string;
  readonly expected: string;
  readonly answered: string;
}

const Call = {
  record: "record",
  identify: "identify",
  read: "read",
  list: "list",
  replay: "replay",
} as const;
/** The longest time one line may take, as ARCHIVE.md §6 measures it; a slower line is a difference. */
const MAX_MILLISECONDS_PER_LINE = 2_000;

/**
 * Writes a line's archive: a text, bytes as `{"base64": …}`, a folder as `{"folder": true}`, or a symbolic link as
 * `{"link": target}`, whose target is named from the link's folder.
 */
function materialize(line: Line, directory: string): void {
  for (const [path, content] of Object.entries((line.files ?? {}) as Record<string, unknown>)) {
    const target = join(directory, path);
    if (typeof content === "object" && content !== null && "folder" in content) {
      mkdirSync(target, { recursive: true });
      continue;
    }
    mkdirSync(dirname(target), { recursive: true });
    if (typeof content === "object" && content !== null && "link" in content) {
      symlinkSync(String(content.link), target);
      continue;
    }
    const bytes =
      typeof content === "string"
        ? content
        : Buffer.from(String((content as { base64: string }).base64), "base64");
    writeFileSync(target, bytes);
  }
}

function recordAnswerOf(line: Line, files: ArchiveFiles): unknown {
  const decision = decisionOf(line);
  const evidence = recordDecision(files, decision);
  if (line.runs !== undefined && recordDecision(files, decision) !== evidence) {
    return "a second record answers another identifier";
  }
  const releaseFile = files.read("releases", documentIdOf(decision.documents));
  return { decision: files.read("decisions", evidence), releaseFile, evidence };
}

function evidenceAnswerOf(files: ArchiveFiles, id: string): unknown {
  const { id: _id, ...evidence } = readDecision(files, id);
  return plainOf(new Map(Object.entries(evidence)));
}

function replayAnswerOf(line: Line, files: ArchiveFiles): unknown {
  const id = line.evidence as string;
  readDecision(files, id);
  const trusted = Array.isArray(line.trusted) ? new Set(line.trusted.map(String)) : undefined;
  return plainOf(new Map(Object.entries(replayDecision(files, id, trusted))));
}

/** The answer of a line's call, or the stage at which it refused, as the line writes them. */
function answerOf(line: Line, files: ArchiveFiles): unknown {
  switch (line.call) {
    case Call.record:
      return recordAnswerOf(line, files);
    case Call.identify:
      return identifierOf(decisionOf(line));
    case Call.read:
      return evidenceAnswerOf(files, line.evidence as string);
    case Call.list:
      return [...decisionsOf(files)];
    default:
      return replayAnswerOf(line, files);
  }
}

/** Every path under the directory with the SHA-256 of a file's bytes or `folder`, as Java's writer answers it. */
function leftOf(directory: string): Record<string, string> {
  const left: Record<string, string> = {};
  for (const name of readdirSync(directory, { recursive: true }).map(String)) {
    const path = join(directory, name);
    const key = relative(directory, path).split(sep).join("/");
    left[key] = statSync(path).isDirectory()
      ? "folder"
      : createHash("sha256").update(readFileSync(path)).digest("hex");
  }
  return left;
}

/** A replay refuses at `read` when the read refuses, else at `replay` (ARCHIVE.md A6). */
function refusedStageOf(line: Line, files: ArchiveFiles): string {
  if (line.call !== Call.replay) {
    return String(line.call);
  }
  try {
    readDecision(files, line.evidence as string);
    return Call.replay;
  } catch {
    return Call.read;
  }
}

function answeredTextOf(line: Line, directory: string): string {
  materialize(line, directory);
  const files = directoryFiles(directory);
  try {
    return sortedTextOf(answerOf(line, files));
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      const stage = refusedStageOf(line, files);
      return stage === Call.record
        ? `invalid at record, leaving ${sortedTextOf(leftOf(directory))}`
        : `invalid at ${stage}`;
    }
    throw failure;
  }
}

function expectedTextOf(line: Line): string {
  if (line.invalid === Call.record) {
    return `invalid at record, leaving ${sortedTextOf(line.left)}`;
  }
  if (typeof line.invalid === "string") {
    return `invalid at ${line.invalid}`;
  }
  if (line.call === Call.record) {
    return sortedTextOf({ decision: line.decision, releaseFile: line.releaseFile, evidence: line.evidence });
  }
  return sortedTextOf(line.expected);
}

function differenceOf(text: string): ArchiveDifference | null {
  const line = lineOf(text);
  const directory = mkdtempSync(join(tmpdir(), "archive-"));
  const start = performance.now();
  try {
    const answered = answeredTextOf(line, directory);
    const elapsed = performance.now() - start;
    const expected = expectedTextOf(line);
    const shown = elapsed > MAX_MILLISECONDS_PER_LINE ? `too slow: ${Math.round(elapsed)} ms` : answered;
    return shown === expected
      ? null
      : { id: String(line.id), label: String(line.label), expected, answered: shown };
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
}

/** The lines of archive.jsonl on which Node's archive answers otherwise than the line states. */
export const archiveDifferencesOf = (lines: readonly string[]): ArchiveDifference[] =>
  lines.map(differenceOf).filter((difference) => difference !== null);
