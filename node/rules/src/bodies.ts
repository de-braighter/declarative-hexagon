import { contractOf, type SchemaTypes } from "./contract.ts";
import { type Data, mappingIn, textIn } from "./document.ts";
import { type Expression, expressionOf, Operation, referenceOf } from "./expression.ts";
import { require } from "./invalid.ts";
import { checkName } from "./names.ts";
import { parse, type Scope } from "./parser.ts";
import { hasSameShape, Kind, recordType, type Type } from "./type.ts";

const FOLD = ["fold", "seed", "step"];

export interface ContractTypes {
  readonly inputs: ReadonlyMap<string, Type>;
  readonly returns: Type | null;
}

export function contractsOf(spec: ReadonlyMap<string, Data>, schemas: SchemaTypes): ContractTypes {
  const inputs = new Map<string, Type>();
  for (const [name, contract] of mappingIn(spec.get("inputs"), "inputs")) {
    checkName(name);
    inputs.set(name, contractOf(contract, schemas));
  }
  const returns = spec.get("returns");
  return { inputs, returns: returns === undefined ? null : contractOf(returns, schemas) };
}

export const scalarOf = (data: Data, scope: Scope): Expression => parse(textIn(data, "expression"), scope);

/** A record of expressions when the document holds a mapping, otherwise one expression. */
export function recordOrScalarOf(data: Data, scope: Scope): Expression {
  if (!(data instanceof Map)) {
    return scalarOf(data, scope);
  }
  const fields = new Map<string, Expression>();
  for (const [name, part] of mappingIn(data, "record")) {
    fields.set(name, scalarOf(part, scope));
  }
  const types = new Map([...fields].map(([name, field]) => [name, field.type]));
  return { operation: Operation.record, type: recordType(types), token: null, arguments: [], fields };
}

function seedOf(seed: Data | undefined, scope: Scope, expected: Type | null): Expression {
  if (Array.isArray(seed) && seed.length === 0) {
    require(expected !== null && expected.kind === Kind.array, "empty array needs an array return type");
    return expressionOf(Operation.empty, expected, null);
  }
  require(seed !== undefined, "expected fold, seed and step");
  return recordOrScalarOf(seed, scope);
}

function stepScopeOf(source: Expression, seed: Expression, scope: Scope): Scope {
  const names = new Map(scope.names);
  names.set("acc", referenceOf("acc", seed.type));
  if (source.type.kind === Kind.array) {
    require(source.operation === Operation.reference, "bind the array before folding");
    names.delete(source.token ?? "");
    names.set("item", referenceOf("item", source.type.item ?? source.type));
  }
  return { names, templates: scope.templates };
}

/** A fold over a count or an array, from its seed through its step. */
export function foldOf(parts: ReadonlyMap<string, Data>, scope: Scope, expected: Type | null): Expression {
  const keys = [...parts.keys()];
  require(keys.length === FOLD.length &&
    FOLD.every((key) => keys.includes(key)), "expected fold, seed and step");
  const source = scalarOf(parts.get("fold") ?? "", scope);
  const kind = source.type.kind;
  require(kind === Kind.array || kind === Kind.integer || kind === Kind.number, "expected count or array");
  const seed = seedOf(parts.get("seed"), scope, expected);
  const step = recordOrScalarOf(parts.get("step") ?? "", stepScopeOf(source, seed, scope));
  require(hasSameShape(seed.type, step.type), "step changes accumulator type");
  return expressionOf(Operation.fold, seed.type, null, source, seed, step);
}
