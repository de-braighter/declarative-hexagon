import type { Expression } from "./expression.ts";
import type { Type } from "./type.ts";

/** A compiled rule: its contracts, its guard, its ordered derivations and the expression of its value. */
export interface Plan {
  readonly name: string;
  readonly inputs: ReadonlyMap<string, Type>;
  readonly returns: Type | null;
  readonly guard: Expression | null;
  readonly derives: ReadonlyMap<string, Expression>;
  readonly body: Expression;
  readonly finish: Expression | null;
}
