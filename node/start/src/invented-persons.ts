import { randomBytes } from "node:crypto";
import { HttpStatus, invalidProblemOf, type Person, Problem } from "@de-braighter/hexagon-flow";
import {
  backOf,
  bringsToken,
  cookieOf,
  decodedOf,
  formEncodedOf,
  parameterOf,
  type Request,
  type SignIn,
  type SignInAnswer,
  SignInPath,
  START_PAGE,
} from "@de-braighter/hexagon-rest";
import { choicePageOf } from "./invented-page.ts";
import type { RolesByName } from "./persons-file.ts";

const KEY_BYTES = 16;
const NAME_BYTES = 4;
/** What a proxy adds. Behind one, the address of this machine no longer keeps strangers out. */
const PROXY_HEADERS: ReadonlySet<string> = new Set(["forwarded", "via", "x-real-ip"]);
const FORWARDED_PREFIX = "x-forwarded-";
/** The methods of the sign-in; RequestMethod of the endpoint holds only those that change nothing. */
const SignInMethod = { get: "GET", post: "POST" } as const;

/** The invented persons, with the address where to begin: whoever knows it may choose a person. */
export interface InventedPersons {
  readonly signIn: SignIn;
  readonly start: string;
}

/**
 * Persons to try an application with, before there is a real sign-in, as Java's InventedPersons. Nobody proves
 * anything: whoever knows the key that is printed at the start chooses who to be. So it is for trying only, and
 * what obviously comes from another machine is refused.
 */
export const inventedPersonsOf = (rolesByName: RolesByName): InventedPersons => {
  const key = randomBytes(KEY_BYTES).toString("hex");
  // Browsers share cookies between the ports of a machine, so each start has its own.
  const cookie = `invented-${randomBytes(NAME_BYTES).toString("hex")}`;
  const persons = { rolesByName, key, cookie };
  return {
    signIn: {
      paths: new Set(Object.values(SignInPath)),
      personOf: (request) => personOf(persons, request),
      agentOf: (request) => agentOf(persons, request),
      answerOf: (request) => answerOf(persons, request),
    },
    start: `${SignInPath.in}?key=${key}`,
  };
};

interface Persons {
  readonly rolesByName: RolesByName;
  readonly key: string;
  readonly cookie: string;
}

/** What the cookie says after the key, or undefined if the key is missing or wrong. */
const chosenOf = (persons: Persons, request: Request): string | undefined => {
  const sent = cookieOf(request, persons.cookie);
  if (sent === undefined) {
    return undefined;
  }
  const [key, ...name] = decodedOf(sent).split(".");
  if (key !== persons.key) {
    return undefined;
  }
  return name.length === 0 ? "" : name.join(".");
};

const personOf = (persons: Persons, request: Request): Person | undefined => {
  if (bringsToken(request)) {
    return agentOf(persons, request);
  }
  refuseProxies(request);
  return personNamed(persons.rolesByName, chosenOf(persons, request));
};

/** Java's replaceFirst of (?i)^bearer +: the word and the spaces after it, in any case. */
const BEARER = /^bearer +/i;

/** The key and the name take the place of what a provider would give to an agent, as in Java. */
const agentOf = (persons: Persons, request: Request): Person | undefined => {
  refuseProxies(request);
  const sent = request.headers.get("authorization");
  if (sent === undefined) {
    return undefined;
  }
  const given = sent.replace(BEARER, "");
  const dot = given.indexOf(".");
  // Java decodes the name only once the key fits, so a wrong name of a wrong key is never read.
  const person =
    dot >= 0 && given.slice(0, dot) === persons.key
      ? personNamed(persons.rolesByName, decodedOf(given.slice(dot + 1)))
      : undefined;
  if (person === undefined) {
    throw new Problem(
      HttpStatus.unauthorized,
      "The header Authorization must be Bearer, the key that the application has printed, a dot and the name of a person",
    );
  }
  return person;
};

/** What an agent sends to act for a person with this name. */
export const bearerOf = (persons: InventedPersons, name: string): string =>
  `Bearer ${persons.start.slice(persons.start.indexOf("=") + 1)}.${formEncodedOf(name)}`;

/** The person with this name, or undefined where the file names nobody so. */
export const personNamed = (rolesByName: RolesByName, name: string | undefined): Person | undefined => {
  const roles = name === undefined ? undefined : rolesByName.get(name);
  if (name === undefined || roles === undefined) {
    return undefined;
  }
  return { name, id: name, has: (role) => roles.has(role) };
};

const answerOf = (persons: Persons, request: Request): SignInAnswer => {
  refuseProxies(request);
  const isPost = request.method === SignInMethod.post;
  if (request.path === SignInPath.out) {
    if (!isPost) {
      return { status: HttpStatus.methodNotAllowed, headers: { Allow: SignInMethod.post } };
    }
    return cookieAnswerOf(
      persons,
      HttpStatus.noContent,
      START_PAGE,
      chosenOf(persons, request) === undefined ? "" : persons.key,
    );
  }
  if (!isPost && request.method !== SignInMethod.get) {
    return {
      status: HttpStatus.methodNotAllowed,
      headers: { Allow: `${SignInMethod.get}, ${SignInMethod.post}` },
    };
  }
  return answerAtTheStart(persons, request, isPost);
};

const answerAtTheStart = (persons: Persons, request: Request, isPost: boolean): SignInAnswer => {
  const chosen = chosenOf(persons, request);
  if (chosen === undefined && persons.key !== parameterOf(request, "key")) {
    throw new Problem(
      HttpStatus.forbidden,
      "Open the address that the application has printed at its start. It holds the key",
    );
  }
  // The key leaves the address, so that it does not stay in the history of the browser.
  if (!isPost && parameterOf(request, "key") !== undefined) {
    const value = chosen === undefined ? persons.key : `${persons.key}.${chosen}`;
    return cookieAnswerOf(
      persons,
      HttpStatus.seeOther,
      `${SignInPath.in}?back=${formEncodedOf(backOf(request))}`,
      value,
    );
  }
  if (!isPost) {
    return choicePageOf(persons.rolesByName, backOf(request));
  }
  const name = parameterOf(request, "person");
  if (name === undefined || !persons.rolesByName.has(name)) {
    throw invalidProblemOf("There is no such person");
  }
  return cookieAnswerOf(persons, HttpStatus.seeOther, backOf(request), `${persons.key}.${name}`);
};

const cookieAnswerOf = (persons: Persons, status: number, to: string, value: string): SignInAnswer => ({
  status,
  headers: {
    Location: to,
    "Set-Cookie": `${persons.cookie}=${formEncodedOf(value)}; Path=/; HttpOnly; SameSite=Lax`,
  },
});

const isProxyHeader = (name: string): boolean => PROXY_HEADERS.has(name) || name.startsWith(FORWARDED_PREFIX);

const refuseProxies = (request: Request): void => {
  if ([...request.headers.keys()].some(isProxyHeader)) {
    throw new Problem(
      HttpStatus.forbidden,
      "Invented persons are for this machine only, and this request came through a proxy",
    );
  }
};
