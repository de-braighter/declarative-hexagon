import {
  type ApplicationFiles,
  type CompileRules,
  Refused,
  type RuleFiles,
  type Rules,
} from "@de-braighter/hexagon-core";
import { compile } from "../compile.ts";
import { compositionsOf } from "../compositions.ts";
import { InvalidRule, require } from "../invalid.ts";
import { schemaTypesOf } from "../schemas.ts";
import { loadVersioned, type VersionedRules } from "../versioned-rules.ts";
import { bindingsOf } from "./bind.ts";
import type { CompiledRules } from "./binding-of.ts";
import { foundTotalOf } from "./totals.ts";

const SCHEMA_PREFIX = "schema:";
/** Java reads every file of the rules as UTF-8 and refuses one that is not. */
// The decoder keeps a byte order mark, so the YAML reader refuses it as Java's does.
const UTF8 = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true });

function textAt(files: ApplicationFiles, file: string): string {
  try {
    return UTF8.decode(files.bytesOf(file));
  } catch {
    throw new InvalidRule(`${file}: the file cannot be read`);
  }
}

const schemaTextsOf = (files: RuleFiles): ReadonlyMap<string, string> =>
  new Map([...files.schemas].map(([name, file]) => [name, textAt(files.files, file)]));

function versionsOf(files: RuleFiles, rules: string, pins: string): VersionedRules {
  const documents = new Map([
    ["rules", textAt(files.files, rules)],
    ["pins", textAt(files.files, pins)],
  ]);
  for (const [name, text] of schemaTextsOf(files)) {
    documents.set(`${SCHEMA_PREFIX}${name}`, text);
  }
  return loadVersioned(documents);
}

/** The rules of a weave file, compiled in the order of Java's Rules.compile. */
function compiledOf(files: RuleFiles): CompiledRules {
  require(files.compositions === undefined ||
    files.rules !== undefined, "compositions require a rule library");
  require(files.pins === undefined || files.rules !== undefined, "pins require a rule library");
  const versions =
    files.pins === undefined || files.rules === undefined
      ? undefined
      : versionsOf(files, files.rules, files.pins);
  const definitions =
    versions?.definitions ??
    (files.rules === undefined
      ? new Map()
      : compile(textAt(files.files, files.rules), schemaTypesOf(schemaTextsOf(files))));
  const compositions =
    files.compositions === undefined
      ? new Map()
      : compositionsOf(textAt(files.files, files.compositions), definitions);
  return {
    definitions,
    compositions,
    ...(versions === undefined ? {} : { versions }),
    context: files.context,
    weave: { files: files.files, path: files.weave },
    ...(files.archive === undefined ? {} : { archive: files.archive }),
  };
}

/** Fills the port of the core: compiles the rules of a weave file, and binds each resource's hooks to them. */
export const compileRules: CompileRules = (files: RuleFiles): Rules => {
  let rules: CompiledRules;
  try {
    rules = compiledOf(files);
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      throw new Refused(`${files.weave}: ${failure.message}`);
    }
    throw failure;
  }
  return {
    bind: (entry, parts, hooks, bindings, state, transitions, others) =>
      bindingsOf(rules, { entry, parts, hooks, state, transitions, others }, bindings),
    total: (entry, specification, type, transitions, others) =>
      foundTotalOf(rules, { entry, transitions, others }, specification, type),
  };
};
