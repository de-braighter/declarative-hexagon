import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";

/** The content of the files of a package by their paths. */
export type Files = Readonly<Record<string, string>>;

const NOTE =
  "{ type: object, required: [id, text], properties: { id: { type: string, readOnly: true }, text: { type: string } } }";

const answersOf = (status: string, schema: string): string =>
  `responses: { "${status}": { description: ok, content: { application/json: { schema: ${schema} } } } }`;

/** A contract of notes, which one can list and create. */
export const NOTES_CONTRACT = `openapi: 3.1.0
info: { title: Notes, version: 1.0.0 }
paths:
  /notes:
    get: { ${answersOf("200", "{ type: array, items: { $ref: '#/components/schemas/Note' } }")} }
    post:
      requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/Note' } } } }
      ${answersOf("201", "{ $ref: '#/components/schemas/Note' }")}
components: { schemas: { Note: ${NOTE} } }
`;

/** A package of notes whose hook waits as many milliseconds as the text of the note says. */
export const NOTES: Files = {
  "package.yaml": 'name: notes\nversion: 1.0.0\nhexagon: "0.1"\n',
  "weave.yaml": "openapi: openapi.yaml\nresources:\n  /notes: { hooks: { usecase.beforeCreate: wait } }\n",
  "openapi.yaml": NOTES_CONTRACT,
  "hooks.js":
    "export const hooks = { wait: (call) => new Promise((done) => setTimeout(done, Number(call.input.text))) };\n",
};

/** Writes the files into a new folder and answers the folder. */
export const folderOf = (files: Files): string => {
  const folder = mkdtempSync(join(tmpdir(), "package-"));
  for (const [path, content] of Object.entries(files)) {
    mkdirSync(dirname(join(folder, path)), { recursive: true });
    writeFileSync(join(folder, path), content);
  }
  return folder;
};

/** The same package without a hook, which every build runs. */
export const NOTES_WITHOUT_HOOK: Files = {
  "package.yaml": 'name: notes\nversion: 1.0.0\nhexagon: "0.1"\n',
  "weave.yaml": "openapi: openapi.yaml\nresources:\n  /notes: {}\n",
  "openapi.yaml": NOTES_CONTRACT,
};
