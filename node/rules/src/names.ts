import { require } from "./invalid.ts";
import { KEYWORDS } from "./primary.ts";

const NAME = /^[A-Za-z_][A-Za-z0-9_]*$/;
const RESERVED: ReadonlySet<string> = new Set([
  "round",
  "has",
  "isNull",
  "append",
  "utf16Length",
  "acc",
  "item",
]);

/** Refuses a name of a rule, an input, a derivation or a template that the language reserves. */
export function checkName(name: string): void {
  require(NAME.test(name) && !KEYWORDS.has(name) && !RESERVED.has(name), `invalid name '${name}'`);
}
