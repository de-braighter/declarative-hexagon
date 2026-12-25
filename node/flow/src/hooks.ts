import { type HookPoint, hookPointOf, type Layer, type Resource } from "@de-braighter/hexagon-core";
import type { Call } from "./call.ts";
import { ruleCheckOf } from "./rule-checks.ts";

/** Handwritten code before or after the work of a part: it reads and changes the call, or throws a Problem to end it. */
export type Hook = (call: Call<unknown, unknown>) => void | Promise<void>;

/** The hooks of one resource, which each part runs before and after its work, as Java's Part.handle does. */
export interface Hooks {
  readonly run: (layer: Layer, isBefore: boolean, call: Call<unknown, unknown>) => Promise<void>;
}

/** The hooks of a resource whose weave file names none. */
export const NO_HOOKS: Hooks = { run: async () => undefined };

interface PlacedHook {
  readonly point: HookPoint;
  readonly hook: Hook;
}

/**
 * The hooks that the weave file names for a resource: a rule that a binding names, or the handwritten code of
 * that name. A name that neither knows is a problem of the start, which has refused it before.
 */
export const hooksOf = (resource: Resource, codeByName: ReadonlyMap<string, Hook>): Hooks => {
  const placedHooks = [...resource.hookNames].flatMap(([key, name]) =>
    placedHooksOf(resource, key, name, codeByName),
  );
  if (placedHooks.length === 0) {
    return NO_HOOKS;
  }
  return {
    run: async (layer, isBefore, call) => {
      for (const placed of placedHooks) {
        if (isAt(placed.point, layer, isBefore, call)) {
          await placed.hook(call);
        }
      }
    },
  };
};

const placedHooksOf = (
  resource: Resource,
  key: string,
  name: string,
  codeByName: ReadonlyMap<string, Hook>,
): readonly PlacedHook[] => {
  const point = hookPointOf(key);
  const binding = resource.ruleBindings.get(name);
  const hook = binding === undefined ? codeByName.get(name) : ruleCheckOf(binding);
  return point === undefined || hook === undefined ? [] : [{ point, hook }];
};

const isAt = (point: HookPoint, layer: Layer, isBefore: boolean, call: Call<unknown, unknown>): boolean =>
  point.layer === layer && point.isBefore === isBefore && point.operation.name === call.operation.name;
