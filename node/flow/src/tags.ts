import { invalidProblemOf } from "./problem.ts";

/** What a caller says in the header If-Match: the versions it knows, or that it accepts any. */
export interface Tags {
  /** The revisions behind the tags; empty with any, and empty if only weak tags were given. */
  readonly revisions: readonly string[];
  readonly isAny: boolean;
}

/** One tag of a list, as RFC 9110 defines it. A weak one never matches here. */
const TAG = /[ \t]*(W\/)?"([\x21\x23-\x7E\x80-\xFF]*)"[ \t]*(,|$)/y;

/** Accepts this version and no other. */
export const onlyTagsOf = (revision: string): Tags => ({ revisions: [revision], isAny: false });

/** The text of a tag in the header ETag. */
export const tagTextOf = (revision: string): string => `"${revision}"`;

/** The tags of the header, or undefined if there is none. A header of another form is a mistake of the caller. */
export const tagsOf = (header: string | undefined): Tags | undefined => {
  if (header === undefined) {
    return undefined;
  }
  if (header.trim() === "*") {
    return { revisions: [], isAny: true };
  }
  const revisions: string[] = [];
  TAG.lastIndex = 0;
  do {
    const tag = TAG.exec(header);
    if (tag === null) {
      throw invalidProblemOf("The header If-Match must be * or a list of tags in quotes");
    }
    if (tag[1] === undefined) {
      revisions.push(tag[2] ?? "");
    }
  } while (TAG.lastIndex < header.length);
  return { revisions, isAny: false };
};

export const isAccepted = (tags: Tags, revision: string): boolean =>
  tags.isAny || tags.revisions.includes(revision);
