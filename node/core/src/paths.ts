/** How the paths of files are put together and taken apart, as `node:path` does it for the disk. */
export interface Paths {
  /** The absolute path that the segments lead to, from the right to the first absolute one. */
  resolve(...segments: string[]): string;
  dirname(path: string): string;
  basename(path: string): string;
  /** The way from a folder to a path. */
  relative(from: string, to: string): string;
}

const ROOT = "/";
const UP = "..";

/** The names on the way from the root, without the ones that lead nowhere. */
const namesOf = (path: string): readonly string[] => {
  const names: string[] = [];
  for (const name of path.split(ROOT)) {
    if (name === UP) {
      names.pop();
    } else if (name !== "" && name !== ".") {
      names.push(name);
    }
  }
  return names;
};

const resolve = (...segments: string[]): string => {
  const start = segments.findLastIndex((segment) => segment.startsWith(ROOT));
  return ROOT + namesOf(segments.slice(Math.max(start, 0)).join(ROOT)).join(ROOT);
};

const relative = (from: string, to: string): string => {
  const start = namesOf(resolve(from));
  const end = namesOf(resolve(to));
  const apart = start.findIndex((name, position) => name !== end[position]);
  const shared = apart < 0 ? start.length : apart;
  return [...start.slice(shared).map(() => UP), ...end.slice(shared)].join(ROOT);
};

/** Paths of names between slashes below one root, which need no disk: a path without a slash before it starts there. */
export const plainPaths: Paths = {
  resolve,
  dirname: (path) => resolve(path, UP),
  basename: (path) => namesOf(path).at(-1) ?? "",
  relative,
};
