import { type ContractTypes, contractsOf, foldOf, recordOrScalarOf, scalarOf } from "./bodies.ts";
import { noSchemas, type SchemaTypes } from "./contract.ts";
import { type Data, documentOf, mappingIn, sequenceIn, textIn } from "./document.ts";
import { type Expression, referenceOf } from "./expression.ts";
import { InvalidRule, require } from "./invalid.ts";
import { checkName } from "./names.ts";
import type { Scope } from "./parser.ts";
import type { Plan } from "./plan.ts";
import { hasSameShape, Kind } from "./type.ts";

const COMMON: ReadonlySet<string> = new Set(["inputs", "guard", "derive", "templates", "returns"]);
const RESULT = ["result"];
const FOLD = ["fold", "seed", "step"];
const FOLD_WITH_FINISH = ["fold", "seed", "step", "finish"];

const haveSameKeys = (keys: readonly string[], expected: readonly string[]): boolean =>
  keys.length === expected.length && expected.every((key) => keys.includes(key));

function checkBodyKeys(spec: ReadonlyMap<string, Data>): void {
  const remaining = [...spec.keys()].filter((key) => !COMMON.has(key));
  const isBody = [RESULT, FOLD, FOLD_WITH_FINISH].some((expected) => haveSameKeys(remaining, expected));
  require(isBody, `expected result or fold, seed, step and optional finish, got [${remaining.join(", ")}]`);
}

function templatesOf(spec: ReadonlyMap<string, Data>): ReadonlyMap<string, string> {
  const templates = new Map<string, string>();
  for (const [name, text] of mappingIn(spec.get("templates") ?? new Map(), "templates")) {
    checkName(name);
    templates.set(name, textIn(text, name));
  }
  return templates;
}

function guardOf(spec: ReadonlyMap<string, Data>, scope: Scope): Expression | null {
  const guard = spec.get("guard");
  if (guard === undefined) {
    return null;
  }
  const expression = scalarOf(guard, scope);
  require(expression.type.kind === Kind.boolean, "guard must be boolean");
  return expression;
}

function derivationsOf(spec: ReadonlyMap<string, Data>, names: Map<string, Expression>, scope: Scope) {
  const derives = new Map<string, Expression>();
  for (const entry of sequenceIn(spec.get("derive") ?? [], "derive")) {
    const definition = mappingIn(entry, "derived binding");
    const [binding] = [...definition];
    require(definition.size === 1 && binding !== undefined, "expected one derived binding");
    const [name, value] = binding;
    checkName(name);
    require(!names.has(name), `duplicate binding '${name}'`);
    const expression = value instanceof Map ? foldOf(value, scope, null) : scalarOf(value, scope);
    derives.set(name, expression);
    names.set(name, referenceOf(name, expression.type));
  }
  return derives;
}

function bodyOf(spec: ReadonlyMap<string, Data>, scope: Scope, contracts: ContractTypes) {
  const result = spec.get("result");
  if (result !== undefined) {
    return { body: recordOrScalarOf(result, scope), finish: null };
  }
  const parts = new Map(FOLD.map((key) => [key, spec.get(key) ?? ""]));
  const body = foldOf(parts, scope, contracts.returns);
  const finish = spec.get("finish");
  if (finish === undefined) {
    return { body, finish: null };
  }
  const accumulator = {
    names: new Map([["acc", referenceOf("acc", body.type)]]),
    templates: scope.templates,
  };
  return { body, finish: recordOrScalarOf(finish, accumulator) };
}

function planOf(name: string, spec: ReadonlyMap<string, Data>, schemas: SchemaTypes): Plan {
  checkBodyKeys(spec);
  const contracts = contractsOf(spec, schemas);
  const names = new Map([...contracts.inputs].map(([input, type]) => [input, referenceOf(input, type)]));
  const scope: Scope = { names, templates: templatesOf(spec) };
  const guard = guardOf(spec, scope);
  const derives = derivationsOf(spec, names, scope);
  const { body, finish } = bodyOf(spec, scope, contracts);
  const returns = contracts.returns;
  require(returns === null || hasSameShape(returns, (finish ?? body).type), "return type mismatch");
  return { name, inputs: contracts.inputs, returns, guard, derives, body, finish };
}

function namedPlanOf(name: string, value: Data, schemas: SchemaTypes): Plan {
  try {
    checkName(name);
    return planOf(name, mappingIn(value, name), schemas);
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      throw new InvalidRule(`Rule '${name}': ${failure.message}`);
    }
    throw failure;
  }
}

/** Compiles every named rule of a document, or refuses the document. */
export function compile(source: string, schemas: SchemaTypes = noSchemas): ReadonlyMap<string, Plan> {
  const document = documentOf(source);
  require(document.size > 0, "expected named rules");
  return new Map([...document].map(([name, value]) => [name, namedPlanOf(name, value, schemas)]));
}
