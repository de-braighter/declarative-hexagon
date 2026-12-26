import type { Declarations, Json, Resource } from "@de-braighter/hexagon-core";
import type { OwnFile } from "./own-files.ts";

/** What the view of one application is drawn from: its declarations, and the problems it finds on the way. */
export interface Drawing {
  readonly declarations: Declarations;
  /** What stands before the paths of the contract, such as /library, or empty where they stay as they are. */
  readonly place: string;
  readonly problems: string[];
  /** The page's own words that the first ui.yaml names for the whole application, if it names any. */
  readonly words?: Json;
  /** Where the page serves the files of the application's own, below its start, such as own/. */
  readonly ownFolder: string;
  /** Where these files go when the view names them, by their path below the start of the page. */
  readonly ownFiles: Map<string, OwnFile>;
  /** The parts of the application's own that ui.yaml names, by the names of their elements. */
  readonly parts?: Json;
}

/** The resource at a path, if the contract offers it over HTTP; a page can show no other. */
export const resourceAt = (drawing: Drawing, path: string): Resource | undefined => {
  const resource = drawing.declarations.resources.get(path);
  return resource?.http === true ? resource : undefined;
};

/** A member of the view, as Jackson's ObjectNode holds it in the order it was put. */
export type ViewObject = Record<string, Json>;
