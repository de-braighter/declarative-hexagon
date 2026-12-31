import {
  type HookPoint,
  hookPointOf,
  type Json,
  type Layer,
  type Resource,
  rereadOf,
} from "@de-braighter/hexagon-core";
import type { Ask } from "./asked.ts";
import type { Call } from "./call.ts";
import { Problem, type PropertyError } from "./problem.ts";
import { isRuleCheck, isRuleOfAction, ruleCheckOf } from "./rule-checks.ts";
import type { HttpStatus } from "./status.ts";

/** What the build hands a hook beside the call, so that a module that imports nothing can end a call. */
export interface HookTools {
  /** The problem to throw, which ends the call with this status, as Java's Problem does. */
  readonly problemOf: (status: HttpStatus, detail: string, errors?: readonly PropertyError[]) => Problem;
}

/**
 * Handwritten code before or after the work of a part: it reads and changes the call, in place or by replacing
 * its input, or throws a problem to end it.
 */
export type Hook = (call: Call<unknown, unknown>, tools: HookTools) => void | Promise<void>;

/** The hooks of one resource, run before and after the work of the use case and of the store, as Java's Part.handle runs them. */
export interface Hooks {
  readonly run: (layer: Layer, isBefore: boolean, call: Call<unknown, unknown>) => Promise<void>;
}

/** The hooks of a resource whose weave file names none. */
export const NO_HOOKS: Hooks = { run: async () => undefined };

/** The handwritten hooks of an application without handwritten code. */
export const NO_HOOKS_BY_NAME: ReadonlyMap<string, Hook> = new Map();

const TOOLS: HookTools = { problemOf: (status, detail, errors = []) => new Problem(status, detail, errors) };

interface PlacedHook {
  readonly point: HookPoint;
  readonly hook: Hook;
}

/**
 * The hooks that the weave file names for a resource: a rule that this build asks as a hook, or the handwritten
 * code of that name. The start has refused every other name before, so meeting one here is a broken invariant.
 */
export const hooksOf = (resource: Resource, hooksByName: ReadonlyMap<string, Hook>, ask?: Ask): Hooks => {
  const placedHooks = [...resource.hookNames].flatMap(([key, name]) =>
    placedHooksOf(resource, key, name, hooksByName, ask),
  );
  if (placedHooks.length === 0) {
    return NO_HOOKS;
  }
  return {
    run: async (layer, isBefore, call) => {
      for (const placed of placedHooks) {
        if (isAt(placed.point, layer, isBefore, call)) {
          await placed.hook(call, TOOLS);
          rereadCall(call);
        }
      }
    },
  };
};

const placedHooksOf = (
  resource: Resource,
  key: string,
  name: string,
  hooksByName: ReadonlyMap<string, Hook>,
  ask: Ask | undefined,
): readonly PlacedHook[] => {
  const point = hookPointOf(key);
  if (point === undefined) {
    return [];
  }
  if (resource.ruleBindings.has(name) && isRuleOfAction(resource, key)) {
    // The use case of the action asks its rule itself, once the state allows the action.
    return [];
  }
  const hook = resource.ruleBindings.has(name) ? ruleHookOf(resource, key, name, ask) : hooksByName.get(name);
  if (hook === undefined) {
    throw new Error(`${resource.path}: hook '${name}' is not registered`);
  }
  return [{ point, hook }];
};

const ruleHookOf = (resource: Resource, key: string, name: string, ask: Ask | undefined): Hook => {
  const binding = resource.ruleBindings.get(name);
  if (binding === undefined || !isRuleCheck(resource, key, name)) {
    throw new Error(`${resource.path}: the rule '${name}' at ${key} is not asked as a hook in this build`);
  }
  return ruleCheckOf(resource, binding, ask);
};

const isAt = (point: HookPoint, layer: Layer, isBefore: boolean, call: Call<unknown, unknown>): boolean =>
  point.layer === layer && point.isBefore === isBefore && point.operation.name === call.operation.name;

/** The values of the call as the hook left them, also where it changed them in place. */
const rereadCall = (call: Call<unknown, unknown>): void => {
  // Every part writes JSON values or texts into a call, and rereadOf leaves a text as it is.
  call.input = rereadOf(call.input as Json);
  if (call.output !== undefined) {
    // The same holds for the output.
    call.output = rereadOf(call.output as Json);
  }
  if (call.arguments !== undefined) {
    // rereadOf answers an object for an object, and the arguments are one.
    call.arguments = rereadOf(call.arguments) as typeof call.arguments;
  }
};
