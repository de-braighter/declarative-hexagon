import { type ContractReading, listText, reportOnce, resolvedIn } from "./contract-document.ts";
import { isList, isObject, type Json, memberOf, membersOf, sizeOf, textOf } from "./json.ts";

/** Who may call an operation, as security in the contract says. */
export interface Access {
  /** Whether everybody may, also without a sign-in. */
  readonly isOpen: boolean;
  /** Sets of roles, each sorted. A person needs all roles of one set, and an empty set fits every signed-in person. */
  readonly alternatives: readonly (readonly string[])[];
}

export const EVERYBODY: Access = { isOpen: true, alternatives: [] };
/** For what cannot be read. */
const NOBODY: Access = { isOpen: false, alternatives: [] };

/** Who may call the operation. It inherits what the document says, and may say something else for itself. */
export const accessOf = (reading: ContractReading, where: string, operation: Json | undefined): Access =>
  memberOf(operation, "security") === undefined
    ? accessOfSecurity(reading, memberOf(reading.document, "security"), "security")
    : accessOfSecurity(reading, memberOf(operation, "security"), where);

const isTexts = (value: Json): boolean => isList(value) && value.every((one) => typeof one === "string");

const isReadable = (security: Json): boolean =>
  isList(security) && security.every((entry) => isObject(entry) && Object.values(entry).every(isTexts));

/** Only a real [] or {} opens an operation. What cannot be read lets nobody in, and is reported. */
const accessOfSecurity = (reading: ContractReading, security: Json | undefined, where: string): Access => {
  if (security === undefined) {
    return EVERYBODY;
  }
  if (!isList(security) || !isReadable(security)) {
    reportOnce(reading, `${where}: security must be a list of entries like { signIn: [ROLE] }`);
    return NOBODY;
  }
  if (security.length === 0) {
    return EVERYBODY;
  }
  const isOpen = security.some((entry) => sizeOf(entry) === 0);
  const alternatives = security.flatMap((entry) => alternativesOf(reading, where, entry));
  reportNeedless(reading, where, alternatives);
  return { isOpen, alternatives };
};

const alternativesOf = (reading: ContractReading, where: string, entry: Json): (readonly string[])[] => {
  if (sizeOf(entry) > 1) {
    const names = membersOf(entry)
      .map(([name]) => name)
      .sort();
    reportOnce(reading, `${where}: two sign-ins at once are not supported, found ${listText(names)}`);
  }
  return membersOf(entry).map(([scheme, roles]) => {
    const sorted = [...new Set(isList(roles) ? roles.map((role) => textOf(role)) : [])].sort();
    checkScheme(reading, where, scheme, sorted.length > 0);
    return sorted;
  });
};

const reportNeedless = (
  reading: ContractReading,
  where: string,
  alternatives: readonly (readonly string[])[],
): void => {
  for (const needed of alternatives) {
    for (const more of alternatives) {
      if (more !== needed && needed.every((role) => more.includes(role))) {
        const enough = needed.length === 0 ? "every signed-in person" : listText(needed);
        reportOnce(reading, `${where}: ${listText(more)} has no effect, because ${enough} is enough`);
      }
    }
  }
};

const checkScheme = (reading: ContractReading, where: string, name: string, namesRoles: boolean): void => {
  const schemes = memberOf(memberOf(reading.document, "components"), "securitySchemes");
  const scheme = resolvedIn(reading, memberOf(schemes, name));
  if (scheme === undefined) {
    reportOnce(reading, `${where}: the contract declares no security scheme '${name}'`);
  } else if (textOf(memberOf(scheme, "type")) !== "http") {
    reportOnce(
      reading,
      `${where}: the security scheme '${name}' must be of type http, whose list may name roles`,
    );
  } else if (namesRoles && textOf(memberOf(reading.document, "openapi")).startsWith("3.0")) {
    reportOnce(reading, `${where}: OpenAPI 3.0 allows no roles here, 3.1 does`);
  }
};
