import { createHash } from "node:crypto";
import { exactTextOf } from "./exact-values.ts";
import type { Expression } from "./expression.ts";
import type { Plan } from "./plan.ts";
import { Rational } from "./rational.ts";
import type { Type } from "./type.ts";
import type { Value } from "./value.ts";

const countOf = (count: number | null): Value => (count === null ? null : Rational.of(count));

/** A type as Java's Kernel writes it into a plan's identity, its kind in capitals. */
function typeValueOf(type: Type | null): Value {
  if (type === null) {
    return null;
  }
  return new Map<string, Value>([
    ["kind", type.kind.toUpperCase()],
    ["nullable", type.nullable],
    ["fields", typesValueOf(type.fields)],
    ["required", [...type.required].sort()],
    ["item", typeValueOf(type.item)],
    ["choices", [...type.choices]],
    ["minimum", type.minimum],
    ["maximum", type.maximum],
    ["minLength", countOf(type.minLength)],
    ["maxLength", countOf(type.maxLength)],
    ["additionalProperties", type.additionalProperties],
    ["streamable", type.streamable],
  ]);
}

const typesValueOf = (types: ReadonlyMap<string, Type>): Value =>
  new Map([...types].map(([name, type]) => [name, typeValueOf(type)]));

function expressionValueOf(expression: Expression | null): Value {
  if (expression === null) {
    return null;
  }
  return new Map<string, Value>([
    ["op", expression.operation],
    ["type", typeValueOf(expression.type)],
    ["token", expression.token],
    ["args", expression.arguments.map(expressionValueOf)],
    ["fields", expressionsValueOf(expression.fields)],
  ]);
}

/** Named expressions keep their order beside them, since the encoding sorts the members of a record. */
function expressionsValueOf(expressions: ReadonlyMap<string, Expression>): Value {
  const values = new Map([...expressions].map(([name, expression]) => [name, expressionValueOf(expression)]));
  return new Map<string, Value>([
    ["order", [...expressions.keys()]],
    ["expressions", values],
  ]);
}

/** The identity of a compiled rule, as Java's Plan.identity gives it: sha256 of its exact text, in hex. */
export function identityOf(plan: Plan): string {
  const value = new Map<string, Value>([
    ["name", plan.name],
    ["inputs", typesValueOf(plan.inputs)],
    ["returns", typeValueOf(plan.returns)],
    ["guard", expressionValueOf(plan.guard)],
    ["derives", expressionsValueOf(plan.derives)],
    ["body", expressionValueOf(plan.body)],
    ["finish", expressionValueOf(plan.finish)],
  ]);
  return createHash("sha256").update(exactTextOf(value), "ascii").digest("hex");
}
