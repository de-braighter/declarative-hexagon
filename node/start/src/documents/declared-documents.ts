import {
  type ApplicationFile,
  type Declarations,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  type Reading,
  type Resource,
  Unreadable,
  yamlOf,
} from "@de-braighter/hexagon-core";
import {
  build,
  type DocumentModel,
  Expressions,
  judge,
  type Source,
  tryDefinition,
} from "@de-braighter/hexagon-documents";
import type { DocumentForm } from "@de-braighter/hexagon-flow";
import { judgeOfSchema, PathStyle } from "@de-braighter/hexagon-schemas";
import documentsSchema from "../../../../schema/documents.schema.json" with { type: "json" };
import { formMistakesOf, formsOf } from "./document-forms.ts";
import { samplesOf } from "./item-samples.ts";
import { type ItemSchema, itemSchemaOf } from "./item-schema.ts";
import { standardDefinitionOf } from "./standard-definition.ts";

/** As Java reads the file: a key twice refuses it, an alias is its anchor's name, and a decimal is a double. */
const DOCUMENTS: Reading = { isStrict: true, expandsAliases: false, holdsDecimalsExactly: false };

const judgeOfFile = judgeOfSchema(documentsSchema, PathStyle.legacy);

/** The keywords by which the schema refuses a key that it does not know. */
const UNKNOWN_KEYWORDS: ReadonlySet<string> = new Set(["additionalProperties", "unevaluatedProperties"]);

/** The document of one resource. */
export interface DeclaredDocument {
  /** The model of the document of an item. Throws where the item does not fit the definition. */
  readonly modelOf: (item: JsonObject) => DocumentModel;
  /** The forms of the document that the contract offers for one item. */
  readonly forms: readonly DocumentForm[];
}

/** The documents that a weave file names, by the path of their resource, and what is wrong with them. */
export interface DeclaredDocuments {
  readonly documentsByPath: ReadonlyMap<string, DeclaredDocument>;
  readonly problems: readonly string[];
}

const NO_DOCUMENTS: DeclaredDocuments = { documentsByPath: new Map(), problems: [] };

/**
 * The documents that the weave file names: one definition per resource, checked against the contract. An entry without
 * a body shows the default document of its resource. Every path of a definition must be a property of the item, and
 * the definition is built with items that the contract allows, so a mistake is one of the start and not of the first
 * print.
 */
export const declaredDocumentsOf = (declarations: Declarations): DeclaredDocuments => {
  if (declarations.documents === undefined) {
    return NO_DOCUMENTS;
  }
  const { file, mistakes } = readFile({ files: declarations.files, path: declarations.documents });
  if (mistakes.length > 0) {
    return { ...NO_DOCUMENTS, problems: mistakes.map((mistake) => `documents: ${mistake}`) };
  }
  const problems: string[] = [];
  const documentsByPath = new Map<string, DeclaredDocument>();
  for (const [path, entry] of membersOf(memberOf(file, "documents"))) {
    const read = documentOf(declarations.resources.get(path), entry);
    problems.push(...read.mistakes.map((mistake) => `documents: ${path}: ${mistake}`));
    if (read.document !== undefined) {
      documentsByPath.set(path, read.document);
    }
  }
  return { documentsByPath, problems };
};

interface ReadFile {
  readonly file: Json;
  readonly mistakes: readonly string[];
}

const readFile = (source: ApplicationFile): ReadFile => {
  try {
    const file = yamlOf(source, DOCUMENTS);
    return { file, mistakes: formMistakesOfFile(file) };
  } catch (error) {
    if (error instanceof Unreadable) {
      return { file: null, mistakes: [error.message] };
    }
    throw error;
  }
};

/** An unknown key fails every form that its block may have, and only the key itself says what is wrong. */
const formMistakesOfFile = (file: Json): readonly string[] => {
  const all = judgeOfFile(file);
  const unknown = all.filter((mistake) => UNKNOWN_KEYWORDS.has(mistake.keyword));
  const told = unknown.length === 0 ? all : unknown;
  return [...new Set(told.map((mistake) => mistake.message))].sort();
};

interface ReadDocument {
  readonly document?: DeclaredDocument;
  readonly mistakes: readonly string[];
}

const documentOf = (resource: Resource | undefined, entry: Json): ReadDocument => {
  if (resource === undefined || !resource.http) {
    return { mistakes: ["the contract has no such resource"] };
  }
  if (resource.files !== undefined) {
    return { mistakes: ["its items are files, which are read as they are"] };
  }
  const schema = itemSchemaOf(resource.schema);
  const source: Source = {
    definition: { ...standardDefinitionOf(resource, schema), ...Object.fromEntries(membersOf(entry)) },
    image: refuseImage,
  };
  const mistakes = [
    ...formMistakesOf(resource.documentTypes),
    ...definitionMistakesOf(source, resource.schema, schema),
  ];
  const modelOf = (item: JsonObject): DocumentModel =>
    build(source, schema.completed(item), undefined, { expressions: Expressions.core });
  return mistakes.length > 0
    ? { mistakes }
    : { document: { modelOf, forms: formsOf(resource.documentTypes, modelOf) }, mistakes };
};

const refuseImage = (path: string): never => {
  throw new Error(`the image ${path} is not given`);
};

const definitionMistakesOf = (source: Source, item: JsonObject, schema: ItemSchema): readonly string[] => {
  try {
    judge(source, undefined, { expressions: Expressions.core, shape: schema.shape });
    if (schema.isCertain) {
      tryDefinition(source, samplesOf(item, schema));
    }
    return [];
  } catch (error) {
    return [error instanceof Error ? error.message : String(error)];
  }
};
