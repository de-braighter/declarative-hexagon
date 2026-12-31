import type { JsonLogicProvider } from "../jsonlogic/provider.ts";
import type { Value } from "../value.ts";
import type { Asked } from "./questions.ts";

/** Where a rule input comes from, as Java's RuleBinding.Kind names it. */
export const SourceKind = {
  proposed: "proposed",
  stored: "stored",
  input: "input",
  context: "context",
  jsonLogic: "jsonLogic",
  asked: "asked",
} as const;
export type SourceKind = (typeof SourceKind)[keyof typeof SourceKind];

/** A property of the proposal or the stored item, an input of an action, a fixed fact of the weave file, or a JsonLogic calculation. */
export interface Source {
  readonly kind: SourceKind;
  readonly property: string;
  readonly value?: Value;
  readonly provider?: JsonLogicProvider;
  readonly arguments: ReadonlyMap<string, Source>;
  /** What the source asks of other items. Its arguments are the values that the question compares with. */
  readonly asked?: Asked;
}
