import type { FoundTotal, Json, JsonObject } from "@de-braighter/hexagon-core";
import { InvalidRule, require } from "../invalid.ts";
import { Kind, scalarType } from "../type.ts";
import type { CompiledRules } from "./binding-of.ts";
import { questionOf, totalOf } from "./questions.ts";
import { namedSourceOf, type Surroundings } from "./sources.ts";

const SOURCE = /^(stored|context)\./;

/** Reads what a total of an item asks at each read, or the first problem with it. */
export function foundTotalOf(
  { context, weave }: CompiledRules,
  resource: Pick<Surroundings, "entry" | "transitions" | "others">,
  specification: Json,
  type: string,
): FoundTotal {
  const { others } = resource;
  const around: Surroundings = { ...resource, context, weave, actions: [] };
  try {
    const expected = scalarType(type === Kind.integer ? Kind.integer : Kind.number);
    const asked = totalOf(others, specification, expected, (source, wanted) => {
      require(SOURCE.test(source), `source '${source}': a total reads the stored item and the context only`);
      return namedSourceOf(around, source, wanted);
    });
    // The schema of the weave file allows nothing else.
    require(asked !== undefined, "expected a sum or a count");
    return {
      total: {
        asks: asked.of,
        description: asked.description,
        questionOf: (item: JsonObject) => questionOf(asked, others.path, { stored: item }, context),
      },
    };
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      return { problem: failure.message };
    }
    throw failure;
  }
}
