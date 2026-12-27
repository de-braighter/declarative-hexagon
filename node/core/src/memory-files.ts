import { type ApplicationFiles, FileKind } from "./files.ts";
import { plainPaths } from "./paths.ts";

/**
 * The files of an application that a program holds itself, by their paths from the folder that they share, such as
 * `weave.yaml` and `library/openapi.yaml`. A page of a browser, a test, or a host that keeps applications in a
 * database gives them so. What it gives is taken now, so a later change of the map changes nothing.
 */
export const memoryFilesOf = (
  contentsByPath: Readonly<Record<string, string | Uint8Array>>,
): ApplicationFiles => {
  const bytesByPath = new Map(
    Object.entries(contentsByPath).map(([path, content]) => [
      plainPaths.resolve(path),
      typeof content === "string" ? new TextEncoder().encode(content) : content,
    ]),
  );
  const pathsIn = (folder: string): readonly string[] => {
    const resolved = plainPaths.resolve(folder);
    const start = resolved === "/" ? resolved : `${resolved}/`;
    return [...bytesByPath.keys()]
      .filter((path) => path.startsWith(start))
      .map((path) => path.slice(start.length));
  };
  return {
    paths: plainPaths,
    kindOf: (path) => {
      if (bytesByPath.has(plainPaths.resolve(path))) {
        return FileKind.file;
      }
      return pathsIn(path).length > 0 ? FileKind.folder : undefined;
    },
    isLink: () => false,
    bytesOf: (path) => {
      const bytes = bytesByPath.get(plainPaths.resolve(path));
      if (bytes === undefined) {
        throw new Error(`${path}: there is no such file`);
      }
      return bytes;
    },
    namesIn: (folder) => [...new Set(pathsIn(folder).map((path) => path.split("/")[0] ?? path))],
  };
};
