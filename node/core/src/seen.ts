import type { Admitted } from "./admitted.ts";
import type { Entry } from "./contract-entry.ts";
import { elementTextsOf, memberOf } from "./json.ts";
import { DefaultPart } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";

/** Who sees the properties that not everybody sees, with a problem for each that does not fit the contract. */
export const seenOf = (reading: ResourceReading): ReadonlyMap<string, Admitted> => {
  const { path, entry, special, problems } = reading;
  if (special.seen.size === 0) {
    return special.seen;
  }
  const whole = partsProblemOf(reading);
  const found = whole === undefined ? propertyProblemsOf(entry, special) : [whole];
  problems.push(...found.map((problem) => `${path}: seen: ${problem}`));
  return found.length === 0 ? special.seen : new Map();
};

const partsProblemOf = ({ http, parts }: ResourceReading): string | undefined => {
  if (parts.driven !== DefaultPart.driven || parts.usecase !== DefaultPart.usecase) {
    return `it needs the use case '${DefaultPart.usecase}' and the driven adapter '${DefaultPart.driven}'`;
  }
  return http ? undefined : "only messages reach the items, and no person sees them";
};

const propertyProblemsOf = (entry: Entry, { seen, state }: ResourceReading["special"]): readonly string[] => {
  const required = new Set(elementTextsOf(memberOf(entry.schema, "required")));
  return [...seen.keys()].flatMap((property) => {
    if (!entry.properties.has(property)) {
      return [`'${property}' is no property of the item`];
    }
    if (property === "id") {
      return ["'id' names the item itself"];
    }
    if (property === state) {
      return [`'${property}' is the state of the item`];
    }
    return required.has(property)
      ? [`'${property}' is required in the contract, but not everybody gets it`]
      : [];
  });
};
