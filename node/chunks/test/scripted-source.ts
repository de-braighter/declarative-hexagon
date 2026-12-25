import { type Json, ruleValueOf, type Value } from "@de-braighter/hexagon-rules";
import { type Delivery, deliveryOf, type Source } from "../src/index.ts";
import { caseStateOf, Fault, type Row, rowAt, type ScriptedCheckpoints, textAt } from "./scripted.ts";

const NO_STEP: Row = new Map();

const itemsAt = (row: Row): Value[] => {
  const items: Json | undefined = row.get("items");
  if (!Array.isArray(items)) {
    throw new TypeError("malformed case: items must be a list");
  }
  return items.map(ruleValueOf);
};

const nextAt = (row: Row): string | null => (row.get("next") === null ? null : textAt(row, "next"));

const isFaultAt = (row: Row, name: string): boolean => row.has(name) && textAt(row, name) === Fault.fails;

/** A source that answers each token by the case's deliveries, unless the step says otherwise. */
export class ScriptedSource implements Source {
  readonly calls: object[] = [];
  private step: Row = NO_STEP;
  /** Another worker goes on once in a step, before the first request of it. */
  private hasProgressed = false;
  private readonly deliveries: Row;
  private readonly checkpoints: ScriptedCheckpoints;

  constructor(deliveries: Row, checkpoints: ScriptedCheckpoints) {
    this.deliveries = deliveries;
    this.checkpoints = checkpoints;
  }

  prepare(step: Row): void {
    this.step = step;
    this.hasProgressed = false;
  }

  request(token: string, limit: number): Promise<Delivery> {
    this.calls.push({ request: token, limit });
    if (this.step.has("progress") && !this.hasProgressed) {
      this.checkpoints.stored = caseStateOf(rowAt(this.step, "progress"));
    }
    this.hasProgressed = true;
    if (isFaultAt(this.step, "request")) {
      return Promise.reject(new Error("the request failed"));
    }
    const delivery = this.step.has("deliver") ? rowAt(this.step, "deliver") : rowAt(this.deliveries, token);
    const sentToken = delivery.has("token") ? textAt(delivery, "token") : token;
    try {
      return Promise.resolve(deliveryOf(sentToken, itemsAt(delivery), nextAt(delivery)));
    } catch (refusal) {
      return Promise.reject(refusal);
    }
  }

  finish(token: string): Promise<void> {
    this.calls.push({ finish: token });
    return isFaultAt(this.step, "finish")
      ? Promise.reject(new Error("the finish failed"))
      : Promise.resolve();
  }
}
