import { evaluate } from "./evaluate.ts";
import { exactTextOf, valueOfExactText } from "./exact-values.ts";
import { type Expression, Operation } from "./expression.ts";
import { identityOf } from "./identity.ts";
import { require } from "./invalid.ts";
import type { Plan } from "./plan.ts";
import { bindingsOf } from "./run.ts";
import { Kind, validate } from "./type.ts";
import { areEqualValues, isRecord, listOf, type RecordValue, type Value } from "./value.ts";

const LITERALS: ReadonlySet<string> = new Set([
  Operation.number,
  Operation.boolean,
  Operation.string,
  Operation.empty,
]);
const CHECKPOINT_MEMBERS = ["context", "identity", "state"];

const isLiteralSeed = (expression: Expression): boolean =>
  LITERALS.has(expression.operation) ||
  (expression.operation === Operation.record && [...expression.fields.values()].every(isLiteralSeed));

/** Whether a rule may fold an ordered delivery page by page: a bare fold over an array input from a literal seed. */
export function isStreamable(plan: Plan): boolean {
  const [source, seed] = plan.body.arguments;
  if (plan.guard !== null || plan.derives.size > 0 || plan.body.operation !== Operation.fold) {
    return false;
  }
  const input = source?.token === null || source === undefined ? undefined : plan.inputs.get(source.token);
  const isArraySource = source?.operation === Operation.reference && source.type.kind === Kind.array;
  return isArraySource && input?.streamable === true && seed !== undefined && isLiteralSeed(seed);
}

/** The parts of a streamable fold: the name of its array input, its seed and its step. */
function foldOf(plan: Plan): { readonly source: string; readonly seed: Value; readonly step: Expression } {
  require(isStreamable(plan), "expected a streamable array fold");
  const [source, seed, step] = plan.body.arguments;
  if (source === undefined || seed === undefined || step === undefined || source.token === null) {
    throw new Error("a streamable fold has a source, a seed and a step");
  }
  return { source: source.token, seed: evaluate(seed, new Map()), step };
}

/** The page's rows, and its other inputs as the context that every page must repeat. */
function splitOf(
  plan: Plan,
  source: string,
  page: ReadonlyMap<string, Value>,
): [readonly Value[], RecordValue] {
  const bindings = bindingsOf(plan, page);
  const rows = listOf(bindings.get(source) ?? null);
  bindings.delete(source);
  return [rows, bindings];
}

function nextStateOf(rows: readonly Value[], state: Value, context: RecordValue, step: Expression): Value {
  const scope = new Map(context);
  let accumulator = state;
  for (const item of rows) {
    scope.set("acc", accumulator);
    scope.set("item", item);
    accumulator = evaluate(step, scope);
  }
  return accumulator;
}

function resultOfState(plan: Plan, accumulator: Value): Value {
  const result = plan.finish === null ? accumulator : evaluate(plan.finish, new Map([["acc", accumulator]]));
  if (plan.returns !== null) {
    validate(plan.returns, result);
  }
  return result;
}

/** The value of a streamable fold over an ordered delivery of pages, as Java's Plan.batches gives it. */
export function resultOfPages(plan: Plan, pages: Iterable<ReadonlyMap<string, Value>>): Value {
  const { source, seed, step } = foldOf(plan);
  let state = seed;
  let fixed: RecordValue | null = null;
  for (const page of pages) {
    const [rows, context] = splitOf(plan, source, page);
    require(fixed === null || areEqualValues(fixed, context), "changed context");
    fixed = context;
    state = nextStateOf(rows, state, context, step);
  }
  require(fixed !== null, "provide at least one delivery");
  return resultOfState(plan, state);
}

/** The saved record of a checkpoint, refused unless this rule wrote it. */
function checkpointRecordOf(plan: Plan, checkpoint: string | null): RecordValue {
  require(checkpoint !== null, "provide at least one delivery");
  const saved = valueOfExactText(checkpoint);
  require(isRecord(saved), "expected object");
  const hasItsMembers = [...saved.keys()].sort().join() === CHECKPOINT_MEMBERS.join();
  require(hasItsMembers && saved.get("identity") === identityOf(plan), "checkpoint belongs to another rule");
  return saved;
}

/** The checkpoint after one more page, as Java's Plan.advance writes it. A null checkpoint starts at the seed. */
export function checkpointAfter(
  plan: Plan,
  checkpoint: string | null,
  page: ReadonlyMap<string, Value>,
): string {
  const { source, seed, step } = foldOf(plan);
  const [rows, context] = splitOf(plan, source, page);
  let state = seed;
  if (checkpoint !== null) {
    const saved = checkpointRecordOf(plan, checkpoint);
    require(areEqualValues(context, saved.get("context") ?? null), "changed context");
    state = saved.get("state") ?? null;
  }
  const result = nextStateOf(rows, state, context, step);
  return exactTextOf(
    new Map<string, Value>([
      ["identity", identityOf(plan)],
      ["context", context],
      ["state", result],
    ]),
  );
}

/** The value of a rule from its last checkpoint, as Java's Plan.finishCheckpoint gives it. */
export function resultOfCheckpoint(plan: Plan, checkpoint: string | null): Value {
  require(isStreamable(plan), "expected a streamable array fold");
  return resultOfState(plan, checkpointRecordOf(plan, checkpoint).get("state") ?? null);
}
