import { execFileSync } from "node:child_process";
import {
  cpSync,
  existsSync,
  globSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";

/*
 * Writes the packages of the Node.js build as JavaScript with types, each ready for npm publish, since Node.js runs
 * no TypeScript below node_modules:
 *
 *   node release/pack.ts <version> <folder>
 *
 * Every package gets the same version and asks for exactly this version of the others.
 */

const NODE_FOLDER = fileURLToPath(new URL("..", import.meta.url));
const REPOSITORY_FOLDER = resolve(NODE_FOLDER, "..");
const REPOSITORY = "git+https://github.com/de-braighter/declarative-hexagon.git";
const OWN_SCOPE = "@de-braighter/";
const VERSION = /^\d+\.\d+\.\d+(-[0-9A-Za-z.]+)?$/;
/** A file that a module names by its place: new URL("../../../ui/", import.meta.url), or an import of JSON. */
const NAMED_FILE = /(?<=new URL\(")\.[^"]+(?=", import\.meta\.url\))|(?<=from ")\.[^"]+\.json(?=")/g;

/** The members of a package.json that the packing reads or changes. */
interface Manifest {
  readonly name: string;
  readonly description: string;
  readonly dependencies?: Readonly<Record<string, string>>;
  readonly bin?: Readonly<Record<string, string>>;
}

const manifestOf = (file: string): Manifest => {
  const manifest: Manifest = JSON.parse(readFileSync(file, "utf8"));
  return manifest;
};

/** Compiles every package at once, into one folder with the folders of the packages. */
const compile = (folder: string): void => {
  const compiler = join(NODE_FOLDER, "node_modules/typescript/bin/tsc");
  const project = join(NODE_FOLDER, "release/tsconfig.json");
  execFileSync(process.execPath, [compiler, "-p", project, "--outDir", folder], { stdio: "inherit" });
};

const javaScriptOf = (path: string): string => path.replace(/\.ts$/, ".js");

/** The package.json of a published package: JavaScript instead of TypeScript, and one version for all. */
const publishedManifestOf = (manifest: Manifest, name: string, version: string): object => {
  const {
    private: _private,
    devDependencies: _development,
    ...kept
  } = manifest as Manifest & {
    readonly private?: boolean;
    readonly devDependencies?: unknown;
  };
  const dependencies = Object.entries(manifest.dependencies ?? {}).map(([dependency, range]) => [
    dependency,
    dependency.startsWith(OWN_SCOPE) ? version : range,
  ]);
  const commands = Object.entries(manifest.bin ?? {}).map(([command, file]) => [command, javaScriptOf(file)]);
  return {
    ...kept,
    version,
    exports: { ".": { types: "./src/index.d.ts", default: "./src/index.js" } },
    ...(commands.length === 0 ? {} : { bin: Object.fromEntries(commands) }),
    dependencies: Object.fromEntries(dependencies),
    engines: { node: ">=24" },
    repository: { type: "git", url: REPOSITORY, directory: `node/${name}` },
    publishConfig: { access: "public" },
  };
};

/**
 * Brings the files that the modules of a package read into the package. Those of the repository, such as the schemas
 * and the page, lie outside of the package today; they go into its folder assets, and the module reads them there.
 */
const bringReadFiles = (name: string, folder: string): void => {
  for (const path of globSync("src/**/*.js", { cwd: folder })) {
    const module = join(folder, path);
    const source = dirname(join(NODE_FOLDER, name, path));
    const code = readFileSync(module, "utf8");
    const brought = code.replace(NAMED_FILE, (address: string) => {
      const file = resolve(source, address);
      const isInside = !relative(join(NODE_FOLDER, name), file).startsWith("..");
      const target = isInside
        ? join(folder, relative(join(NODE_FOLDER, name), file))
        : join(folder, "assets", relative(REPOSITORY_FOLDER, file));
      if (!existsSync(target)) {
        cpSync(file, target, { recursive: true });
      }
      const slash = address.endsWith("/") ? "/" : "";
      return isInside ? address : relative(dirname(module), target).replaceAll("\\", "/") + slash;
    });
    writeFileSync(module, brought);
  }
};

/** What npm shows for a package without a README of its own. */
const readmeOf = ({ name, description }: Manifest): string => `# ${name}

${description}

It is a part of [Declarative Hexagon](https://github.com/de-braighter/declarative-hexagon), whose [README of the Node.js build](https://github.com/de-braighter/declarative-hexagon/blob/main/node/README.md) says how the packages belong together.
`;

const packPackage = (name: string, compiled: string, version: string, target: string): void => {
  const folder = join(target, name);
  cpSync(join(compiled, name), folder, { recursive: true });
  bringReadFiles(name, folder);
  const source = manifestOf(join(NODE_FOLDER, name, "package.json"));
  const manifest = publishedManifestOf(source, name, version);
  writeFileSync(join(folder, "package.json"), `${JSON.stringify(manifest, undefined, 2)}\n`);
  cpSync(join(REPOSITORY_FOLDER, "LICENSE"), join(folder, "LICENSE"));
  const ownReadme = join(NODE_FOLDER, name, "README.md");
  if (existsSync(ownReadme)) {
    cpSync(ownReadme, join(folder, "README.md"));
  } else {
    writeFileSync(join(folder, "README.md"), readmeOf(source));
  }
};

const packAll = (version: string, target: string): void => {
  const compiled = mkdtempSync(join(tmpdir(), "hexagon-pack-"));
  try {
    compile(compiled);
    mkdirSync(target, { recursive: true });
    for (const manifest of globSync("*/package.json", { cwd: NODE_FOLDER })) {
      packPackage(dirname(manifest), compiled, version, target);
    }
  } finally {
    rmSync(compiled, { recursive: true });
  }
};

const [version, target] = process.argv.slice(2);
if (version === undefined || target === undefined || !VERSION.test(version)) {
  console.error("Usage: node release/pack.ts <version, such as 0.1.0> <folder>");
  process.exit(2);
}
packAll(version, resolve(target));
