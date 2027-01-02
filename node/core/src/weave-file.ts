import type { ValidateFunction } from "ajv";
import { Ajv2020 } from "ajv/dist/2020.js";
import weaveSchema from "../../../schema/weave.schema.json" with { type: "json" };
import type { ApplicationFile } from "./files.ts";
import {
  elementTextsOf,
  isObject,
  type Json,
  type JsonObject,
  listOfTexts,
  memberOf,
  membersOf,
  textAt,
} from "./json.ts";
import { type Delegates, delegatesOf, optionalText, type Special, specialOf, textsOf } from "./special.ts";
import { WEAVE, yamlOf } from "./yaml-file.ts";

/** A weave file whose form its schema refuses. Nothing of it is read. */
export class Refused extends Error {
  override readonly name = "Refused";
}

/** A part as the weave file names it. */
export interface Use {
  /** The weave file of the part, or of the contract it asks for. */
  readonly use: string;
  /** Whether the part is only asked for by its contract, so that its name is an open place. */
  readonly isOpen: boolean;
  readonly at?: string;
}

/** The names of the other files that a weave file names, beside it. */
export const FileKey = {
  openapi: "openapi",
  asyncapi: "asyncapi",
  rules: "rules",
  compositions: "compositions",
  pins: "pins",
  archive: "archive",
  ui: "ui",
  documents: "documents",
  migrations: "migrations",
} as const;
export type FileKey = (typeof FileKey)[keyof typeof FileKey];

export interface WeaveFile {
  readonly files: Partial<Record<FileKey, string>>;
  /** The fixed facts, as the file holds them, so a fact written as 24.0 stays a decimal. */
  readonly context: JsonObject;
  readonly delegates?: Delegates;
  /** Every resource that the file weaves, also one that says nothing. */
  readonly resources: ReadonlyMap<string, Special>;
  readonly parts: ReadonlyMap<string, Use>;
  /** What the application does not offer to the outside: a path, a call or the address of a message. */
  readonly hide: readonly string[];
  /** What fills an open place, such as library.store, by the name of an offer in the catalogue. */
  readonly set: ReadonlyMap<string, string>;
  /** Whether the file is a contract only, with an outside and no inside. */
  readonly isContract: boolean;
  /** The weave files of the contracts this application says it implements, as written. */
  readonly implements: readonly string[];
}

let validator: ValidateFunction | undefined;

/** The form of the weave file is defined once, in a JSON Schema that every language can use. */
const validatorOf = (): ValidateFunction => {
  const known = validator ?? new Ajv2020({ allErrors: true, strict: false }).compile(weaveSchema);
  validator = known;
  return known;
};

/** Reads a weave file, or throws Refused or Unreadable. */
export const weaveFileOf = (file: ApplicationFile): WeaveFile => {
  const tree = yamlOf(file, WEAVE);
  const validate = validatorOf();
  if (!validate(tree)) {
    const mistakes = (validate.errors ?? [])
      .map((error) => `${error.instancePath} ${error.message ?? ""}`)
      .sort();
    throw new Refused(`${file.path}:\n- ${mistakes.join("\n- ")}`);
  }
  const files: Partial<Record<FileKey, string>> = {};
  for (const key of Object.values(FileKey)) {
    const value = memberOf(tree, key);
    if (typeof value === "string") {
      files[key] = value;
    }
  }
  return {
    files,
    context: contextOf(memberOf(tree, "context")),
    ...delegatesPart(memberOf(tree, "delegates")),
    resources: new Map(
      membersOf(memberOf(tree, "resources")).map(([path, special]) => [path, specialOf(special)]),
    ),
    hide: elementTextsOf(memberOf(tree, "hide")),
    set: textsOf(memberOf(tree, "set")),
    isContract: memberOf(tree, "contract") === true,
    implements: listOfTexts(memberOf(tree, "implements")),
    parts: new Map(membersOf(memberOf(tree, "parts")).map(([name, part]) => [name, useOf(part)])),
  };
};

const delegatesPart = (value: Json | undefined): { delegates?: Delegates } =>
  value === undefined || value === null ? {} : { delegates: delegatesOf(value) };

/** The form of the file allows either use or contract, never both and never neither. */
const useOf = (value: Json): Use => {
  const isOpen = memberOf(value, "use") === undefined;
  return { use: textAt(value, isOpen ? "contract" : "use"), isOpen, ...optionalText(value, "at") };
};

const contextOf = (value: Json | undefined): JsonObject => (isObject(value) ? value : {});
