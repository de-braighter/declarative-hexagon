import { type Checkpoints, type Delivery, Phase, type State, stateOf } from "@de-braighter/hexagon-chunks";
import { exactTextOf, type Value } from "@de-braighter/hexagon-rules";
import {
  type ChunkSession,
  chunkCheckpointsOf,
  type Transact,
  type VersionedChunkSource,
  versionedChunkSourceOf,
} from "../src/index.ts";
import {
  type Json,
  limitOf,
  MALFORMED,
  numberOf,
  priceOf,
  type Step,
  stepOf,
  textOf,
} from "./chunk-store-json.ts";

const TOKEN = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/g;
const PLACEHOLDER = /\{token\d+\}/g;
const OK = "ok";

/** One case on a fresh database, as Java's ChunkStoreCases runs it: tokens written as {token1}, {token2} and so on. */
export class ChunkStoreRun {
  private readonly sessions = new Map<string, ChunkSession>();
  private readonly checkpoints = new Map<string, Checkpoints>();
  private readonly lastDeliveries = new Map<string, Delivery>();
  private readonly placeholders = new Map<string, string>();
  private source: VersionedChunkSource | undefined;

  private readonly transact: Transact;

  constructor(transact: Transact) {
    this.transact = transact;
  }

  async answerOf(step: Step): Promise<Json> {
    try {
      return this.written(await this.done(step));
    } catch (failure) {
      return { refused: failure instanceof Error ? failure.message : String(failure) };
    }
  }

  private async done(step: Step): Promise<Json> {
    const run = step.run === undefined ? "" : textOf(step, "run");
    const kind = textOf(step, "do");
    if (kind === "put" || kind === "remove") {
      return this.changed(step, kind);
    }
    if (kind === "open" || kind === "collect") {
      return this.opened(run, kind);
    }
    if (kind === "checkpoint" || kind === "load" || kind === "commit") {
      return this.checkpointed(run, step, kind);
    }
    if (kind === "request" || kind === "finish" || kind === "cancel") {
      return this.read(run, step, kind);
    }
    throw new Error(`unknown step ${kind}`);
  }

  private async changed(step: Step, kind: string): Promise<Json> {
    const id = textOf(step, "id");
    if (kind === "put") {
      const price = textOf(step, "price");
      const item = new Map<string, Value>([
        ["id", id],
        ["price", priceOf(price)],
      ]);
      await (await this.sourceOf()).put(id, price, item);
    } else {
      await (await this.sourceOf()).remove(id);
    }
    return OK;
  }

  private async opened(run: string, kind: string): Promise<Json> {
    if (kind === "collect") {
      return (await this.sourceOf()).collect();
    }
    // A new instance each time, as a process that starts again opens it.
    this.source = await versionedChunkSourceOf(this.transact);
    const session = await this.source.open(run);
    this.sessions.set(run, session);
    return { first: session.first };
  }

  private async read(run: string, step: Step, kind: string): Promise<Json> {
    const session = this.sessionOf(run);
    if (kind === "request") {
      const delivery = await session.request(this.tokenOf(run, step), limitOf(step));
      this.lastDeliveries.set(run, delivery);
      return { token: delivery.token, items: exactTextOf(delivery.items), next: delivery.next };
    }
    if (kind === "finish") {
      await session.finish(this.tokenOf(run, step));
    } else {
      await session.cancel();
    }
    return OK;
  }

  private async checkpointed(run: string, step: Step, kind: string): Promise<Json> {
    if (kind === "checkpoint") {
      this.checkpoints.set(run, await chunkCheckpointsOf(this.transact, run, this.tokenOf(run, step)));
      return OK;
    }
    const checkpoints = this.checkpoints.get(run);
    if (checkpoints === undefined) {
      throw new Error(`the case has no checkpoints of ${run}`);
    }
    if (kind === "load") {
      return stateJsonOf(await checkpoints.load());
    }
    return checkpoints.commit(this.stateOf(run, stepOf(step.expected)), this.stateOf(run, stepOf(step.next)));
  }

  private async sourceOf(): Promise<VersionedChunkSource> {
    this.source ??= await versionedChunkSourceOf(this.transact);
    return this.source;
  }

  private sessionOf(run: string): ChunkSession {
    const session = this.sessions.get(run);
    if (session === undefined) {
      throw new Error(`the case has not opened ${run}`);
    }
    return session;
  }

  private tokenOf(run: string, step: Step): string {
    const named = textOf(step, "token");
    const last = this.lastDeliveries.get(run);
    if (named === "first") {
      return this.sessionOf(run).first;
    }
    if (named === "last") {
      return last?.token ?? "none";
    }
    if (named === "next") {
      return last?.next ?? "none";
    }
    return named.replace(PLACEHOLDER, (placeholder) => this.realOf(placeholder));
  }

  private stateOf(run: string, state: Step): State {
    const checkpoint = typeof state.checkpoint === "string" ? state.checkpoint : null;
    const result = typeof state.result === "string" ? state.result : null;
    const revision = BigInt(numberOf(state, "revision"));
    const phase = Object.values(Phase).find((known) => known === state.phase);
    if (phase === undefined) {
      throw new TypeError(MALFORMED);
    }
    return stateOf(revision, phase, this.tokenOf(run, state), checkpoint, result);
  }

  private realOf(placeholder: string): string {
    return [...this.placeholders].find(([, written]) => written === placeholder)?.[0] ?? placeholder;
  }

  private written(answer: Json): Json {
    if (typeof answer === "string") {
      return answer.replace(TOKEN, (real) => this.placeholderOf(real));
    }
    if (answer === null || typeof answer !== "object" || Array.isArray(answer)) {
      return answer;
    }
    return Object.fromEntries(Object.entries(answer).map(([member, value]) => [member, this.written(value)]));
  }

  private placeholderOf(real: string): string {
    const known = this.placeholders.get(real);
    if (known !== undefined) {
      return known;
    }
    const placeholder = `{token${this.placeholders.size + 1}}`;
    this.placeholders.set(real, placeholder);
    return placeholder;
  }
}

const stateJsonOf = (state: State): Json => ({
  revision: Number(state.revision),
  phase: state.phase,
  token: state.token,
  checkpoint: state.checkpoint,
  result: state.result,
});
