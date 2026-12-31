import { type Channel, channelsOf } from "./channels.ts";
import { entriesOf } from "./contract.ts";
import type { Entry } from "./contract-entry.ts";
import { type ApplicationFile, type ApplicationFiles, fileBesideOf } from "./files.ts";
import { referenceProblemsOf } from "./item-references.ts";
import { memberOf, textAt } from "./json.ts";
import { messagesEntryOf } from "./messages-entry.ts";
import { contractOf, mistakesOf } from "./openapi.ts";
import { DefaultPart, type Resource, tracksRevision } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import { partsOf, resourceOf } from "./resource-of.ts";
import { type CompileRules, compileNoRules, type Rules } from "./rules-port.ts";
import { FileKey, type WeaveFile, weaveFileOf } from "./weave-file.ts";

/** Another weave file as a part of this one. */
export interface Mount {
  readonly weaveFile: string;
  /** Whether only the contract of the part is named, so that somebody has to choose an application for it. */
  readonly isOpen: boolean;
  /** The path under which its resources are reached; absent if they keep their paths. */
  readonly at?: string;
}

/**
 * The weave file and the contracts it names, read and checked against each other. It needs no code of the
 * application, so a generator can work from it as well as the weaver.
 */
export interface Declarations {
  /** The files that these ones were read from, where every path in here leads. */
  readonly files: ApplicationFiles;
  /** The resources by path, as far as they could be read. Use them only if there are no problems. */
  readonly resources: ReadonlyMap<string, Resource>;
  readonly channels: ReadonlyMap<string, Channel>;
  readonly title?: string;
  /** The file that says how the pages differ from the contract. */
  readonly ui?: string;
  /** The file that declares the documents of the resources. */
  readonly documents?: string;
  /** The file that says what has happened to the data where the contract alone does not. */
  readonly migrations?: string;
  /** The weave files this one is made of, by the name it gives them. */
  readonly parts: ReadonlyMap<string, Mount>;
  /** What the application does not offer to the outside: a path, a call or the address of a message. */
  readonly hide: readonly string[];
  /** What fills an open place, by the place. */
  readonly set: ReadonlyMap<string, string>;
  /** Whether the file is a contract only: it says what holds and has no inside, so nobody can run it. */
  readonly isContract: boolean;
  /** The weave files of the contracts this application says it implements, as absolute paths. */
  readonly implements: readonly string[];
  /** By path and address, whether somebody outside must send a received message. */
  readonly required: ReadonlyMap<string, ReadonlyMap<string, boolean>>;
  /** Everything that does not fit together. */
  readonly problems: readonly string[];
}

/** Mistakes in how the files fit together are problems; a weave file of a wrong form throws Refused or Unreadable. */
export const declarationsOf = (
  weaveFile: ApplicationFile,
  compileRules: CompileRules = compileNoRules,
): Declarations => {
  const file = weaveFileOf(weaveFile);
  const fileOf = (key: FileKey): ApplicationFile | undefined => {
    const name = file.files[key];
    return name === undefined ? undefined : fileBesideOf(weaveFile, name);
  };
  const problems: string[] = [];
  const contractFile = fileOf(FileKey.openapi);
  const openapi = contractFile === undefined ? undefined : contractOf(contractFile, problems);
  if (openapi !== undefined) {
    problems.push(...mistakesOf(openapi));
  }
  const contract = openapi === undefined ? new Map<string, Entry>() : entriesOf(openapi, problems);
  const asyncapi = fileOf(FileKey.asyncapi);
  const channels = asyncapi === undefined ? new Map<string, Channel>() : channelsOf(asyncapi, problems);
  const rules = compileRules(ruleFilesOf(weaveFile, file, fileOf));
  const resources = resourcesOf({ file, contract, channels, rules, problems });
  checkStoredRuleTables(resources, problems);
  problems.push(...referenceProblemsOf(resources));
  const info = openapi === undefined ? undefined : memberOf(openapi, "info");
  const titleValue = memberOf(info, "title");
  // As Jackson's asText(null): a missing title or null is none, any other value its text, 100.0 as 1E+2.
  const title = titleValue === undefined || titleValue === null ? undefined : textAt(info, "title");
  return {
    files: weaveFile.files,
    resources,
    channels,
    ...(title === undefined ? {} : { title }),
    ...optionalFile("ui", fileOf(FileKey.ui)),
    ...optionalFile("documents", fileOf(FileKey.documents)),
    ...optionalFile("migrations", fileOf(FileKey.migrations)),
    parts: mountsOf(weaveFile, file),
    hide: file.hide,
    set: new Map([...file.set].sort(([first], [second]) => (first < second ? -1 : 1))),
    isContract: file.isContract,
    implements: file.implements.map((contract) => fileBesideOf(weaveFile, contract).path),
    required: new Map(
      [...resources.values()].filter(isRequiring).map((resource) => [resource.path, resource.required]),
    ),
    problems,
  };
};

const isRequiring = (resource: Resource): boolean => resource.required.size > 0;

const optionalFile = (name: string, file: ApplicationFile | undefined): Record<string, string> =>
  file === undefined ? {} : { [name]: file.path };

const ruleFilesOf = (
  weaveFile: ApplicationFile,
  file: WeaveFile,
  fileOf: (key: FileKey) => ApplicationFile | undefined,
) => {
  const contract = fileOf(FileKey.openapi);
  return {
    ...optionalFile("rules", fileOf(FileKey.rules)),
    ...optionalFile("compositions", fileOf(FileKey.compositions)),
    ...optionalFile("pins", fileOf(FileKey.pins)),
    ...optionalFile("archive", fileOf(FileKey.archive)),
    schemas: new Map(contract === undefined ? [] : [["openapi", contract.path]]),
    context: file.context,
    weave: weaveFile.path,
    files: weaveFile.files,
  };
};

const mountsOf = (weaveFile: ApplicationFile, file: WeaveFile): ReadonlyMap<string, Mount> =>
  new Map(
    [...file.parts].map(([name, part]) => [
      name,
      {
        weaveFile: fileBesideOf(weaveFile, part.use).path,
        isOpen: part.isOpen,
        ...(part.at === undefined ? {} : { at: part.at }),
      },
    ]),
  );

interface Weaving {
  readonly file: WeaveFile;
  readonly contract: ReadonlyMap<string, Entry>;
  readonly channels: ReadonlyMap<string, Channel>;
  readonly rules: Rules;
  readonly problems: string[];
}

const NOTHING = {
  columns: new Map(),
  references: new Map(),
  actions: new Map(),
  receive: new Map(),
  send: new Map(),
  required: new Map(),
  hooks: new Map(),
  ruleBindings: new Map(),
} as const;

const resourcesOf = (weaving: Weaving): ReadonlyMap<string, Resource> => {
  const { file, contract, problems } = weaving;
  const http = file.files.openapi !== undefined;
  const paths = [...new Set([...contract.keys(), ...file.resources.keys()])].sort();
  const resources = new Map<string, Resource>();
  for (const path of paths) {
    const special = file.resources.get(path) ?? NOTHING;
    const entry = http ? contract.get(path) : messagesEntryOf(path, special, weaving.channels, problems);
    if (entry === undefined) {
      if (http) {
        problems.push(`${path}: woven, but there is no usable resource in the contract`);
      }
    } else if (!file.resources.has(path)) {
      problems.push(`${path}: in the contract, but not woven`);
    } else {
      const parts = partsOf(special, file.delegates);
      const reading: ResourceReading = {
        path,
        http,
        entry,
        special,
        parts,
        channels: weaving.channels,
        problems,
      };
      resources.set(path, resourceOf(reading, weaving.rules));
    }
  }
  return resources;
};

/** Every writer sharing a revision-protected table needs the same storage protocol. */
const checkStoredRuleTables = (resources: ReadonlyMap<string, Resource>, problems: string[]): void => {
  const all = [...resources.values()];
  const tables = new Set(all.filter(tracksRevision).map((resource) => resource.table));
  for (const table of tables) {
    const paths = all
      .filter((resource) => resource.parts.driven === DefaultPart.driven && resource.table === table)
      .map((resource) => resource.path);
    if (paths.length > 1) {
      problems.push(`Revision-protected table '${table}' is woven by [${paths.join(", ")}]`);
    }
  }
};
