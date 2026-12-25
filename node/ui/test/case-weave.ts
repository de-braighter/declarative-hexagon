import { copyFileSync, mkdtempSync, readdirSync, readFileSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { basename, dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

export const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "../../..");

/** One shared case of the page: a weave file, from the root of the repository, and the text of its ui.yaml. */
export interface UiCase {
  readonly name: string;
  readonly input: { readonly weave: string; readonly ui?: string; readonly uiHex?: string };
}

/** The weave file of a case. With a text of ui.yaml, a copy of its folder that names the file. */
export const weaveOf = (input: UiCase["input"]): string => {
  const weave = join(ROOT, input.weave);
  if (input.ui === undefined && input.uiHex === undefined) {
    return weave;
  }
  const folder = mkdtempSync(join(tmpdir(), "ui-case"));
  for (const name of readdirSync(dirname(weave))) {
    if (statSync(join(dirname(weave), name)).isFile()) {
      copyFileSync(join(dirname(weave), name), join(folder, name));
    }
  }
  // A text that is no UTF-8 is written in hex.
  writeFileSync(
    join(folder, "ui.yaml"),
    input.uiHex === undefined ? (input.ui ?? "") : Buffer.from(input.uiHex, "hex"),
  );
  const copy = join(folder, basename(weave));
  writeFileSync(copy, `ui: ui.yaml\n${readFileSync(weave, "utf8")}`);
  return copy;
};
