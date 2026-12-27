import { readFileSync } from "node:fs";

/*
 * Compares the version of a release with those that the sources name, so that a build says of itself what it is:
 *
 *   node release/check-version.ts v0.1.0
 */

const readText = (path: string): string => readFileSync(new URL(path, import.meta.url), "utf8");

const wanted = (process.argv[2] ?? "").replace(/^v/, "");
const versionsByFile = {
  "node/start/package.json": /"version": "([^"]+)"/.exec(readText("../start/package.json"))?.[1],
  "node/mcp/src/results.ts": /\["version", "([^"]+)"\]/.exec(readText("../mcp/src/results.ts"))?.[1],
  "java/pom.xml": /<version>([^<]+?)(-SNAPSHOT)?<\/version>/.exec(readText("../../java/pom.xml"))?.[1],
};
const wrong = Object.entries(versionsByFile).filter(([, version]) => version !== wanted);
for (const [file, version] of wrong) {
  console.error(`${file} names the version ${version}, and the release ${wanted}`);
}
process.exitCode = wrong.length === 0 ? 0 : 1;
