import { type Json, NumberText } from "@de-braighter/hexagon-rules";
import { type Checkpoints, Phase, type State, stateOf } from "../src/index.ts";

/** A member of a case: a step, a state, a delivery or the case itself. */
export type Row = ReadonlyMap<string, Json>;

/** The faults that a step of a case may script, as the README of the cases names them. */
export const Fault = { fails: "fails", lost: "lost" } as const;
export type Fault = (typeof Fault)[keyof typeof Fault];

const NO_STEP: Row = new Map();
const PHASES: readonly string[] = Object.values(Phase);

/** A case that breaks its own form is a fault of the case, never an answer of a worker. */
const refuseCase = (what: string): never => {
  throw new TypeError(`malformed case: ${what}`);
};

export const textAt = (row: Row, name: string): string => {
  const member = row.get(name);
  return typeof member === "string" ? member : refuseCase(`${name} must be a text`);
};

const textOrNullAt = (row: Row, name: string): string | null =>
  row.get(name) === null ? null : textAt(row, name);

export const rowAt = (row: Row, name: string): Row => {
  const member = row.get(name);
  return member instanceof Map ? member : refuseCase(`${name} must be an object`);
};

/** A whole number of a case, which the JSON of the rules reads as its text. */
export const wholeNumberAt = (row: Row, name: string): bigint => {
  const member = row.get(name);
  const isWhole = member instanceof NumberText && /^-?\d+$/.test(member.text);
  return isWhole ? BigInt(member.text) : refuseCase(`${name} must be a whole number`);
};

const isFaultAt = (row: Row, name: string, fault: Fault): boolean =>
  row.has(name) && textAt(row, name) === fault;

/** A state of a case, through the same rules as the worker's own states. */
export function caseStateOf(row: Row): State {
  const phase = textAt(row, "phase");
  const isPhase = (text: string): text is Phase => PHASES.includes(text);
  return stateOf(
    wholeNumberAt(row, "revision"),
    isPhase(phase) ? phase : refuseCase(`phase ${phase}`),
    textAt(row, "token"),
    textOrNullAt(row, "checkpoint"),
    textOrNullAt(row, "result"),
  );
}

/** A state as the answers write it, with the revision as a number of all its digits. */
export const stateJsonOf = (state: State): string =>
  `{"revision":${state.revision},"phase":${JSON.stringify(state.phase)},"token":${JSON.stringify(state.token)},` +
  `"checkpoint":${JSON.stringify(state.checkpoint)},"result":${JSON.stringify(state.result)}}`;

/** A store of one state whose commit may lose its answer, and which another worker may move after two loads. */
export class ScriptedCheckpoints implements Checkpoints {
  stored: State;
  private step: Row = NO_STEP;
  private loads = 0;

  constructor(stored: State) {
    this.stored = stored;
  }

  prepare(step: Row): void {
    this.step = step;
    this.loads = 0;
  }

  load(): Promise<State> {
    const answer = this.stored;
    this.loads += 1;
    if (this.loads === 2 && this.step.has("later")) {
      this.stored = caseStateOf(rowAt(this.step, "later"));
    }
    return Promise.resolve(answer);
  }

  commit(expected: State, next: State): Promise<boolean> {
    if (stateJsonOf(this.stored) !== stateJsonOf(expected)) {
      return Promise.resolve(false);
    }
    this.stored = next;
    if (isFaultAt(this.step, "commit", Fault.lost)) {
      return Promise.reject(new Error("the answer of the commit was lost"));
    }
    return Promise.resolve(true);
  }
}
