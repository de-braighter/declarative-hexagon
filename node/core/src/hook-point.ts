import { type Operation, operationNamed } from "./operation.ts";

/** The layers of the hexagon, in which a hook may stand. */
export const Layer = { driving: "driving", usecase: "usecase", driven: "driven" } as const;
export type Layer = (typeof Layer)[keyof typeof Layer];

/** A step that can be overridden, such as usecase.beforeCreate. */
export interface HookPoint {
  readonly layer: Layer;
  /** Whether it comes before the operation, not after it. */
  readonly isBefore: boolean;
  readonly operation: Operation;
}

/** Not a step, but an extension of the default query. */
export const QUERY_HOOK = "driven.query";

const KEY = /^(driving|usecase|driven)\.(before|after)([A-Z][A-Za-z0-9]*)$/;

const LAYERS: readonly string[] = Object.values(Layer);

const isLayer = (word: string | undefined): word is Layer => LAYERS.includes(word ?? "");

/** The point that a key names, or undefined. */
export const hookPointOf = (key: string): HookPoint | undefined => {
  const match = KEY.exec(key);
  const layer = match?.[1];
  if (!isLayer(layer)) {
    return undefined;
  }
  return { layer, isBefore: match?.[2] === "before", operation: operationNamed(match?.[3] ?? "") };
};
