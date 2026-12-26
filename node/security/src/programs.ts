/** The roles of each program that may act in its own name, without a person, by its name at the provider. */
export type Programs = ReadonlyMap<string, ReadonlySet<string>>;

/** What stands around a name: the spaces and the ends of lines that every language of this project takes alike. */
const AROUND = /^[ \t\r\n]+|[ \t\r\n]+$/g;

/**
 * Reads `approval-robot=LEAD;importer=STAFF,LEAD`, as Java's Programs. Nothing written admits no program. They come
 * from the environment, so whoever runs the application admits them, and nobody at the provider can.
 */
export const programsOf = (variable: string, text: string): Programs => {
  const rolesByProgram = new Map<string, ReadonlySet<string>>();
  if (trimmedOf(text) === "") {
    return rolesByProgram;
  }
  for (const entry of text.split(";")) {
    const [name = "", roles = "", ...more] = entry.split("=").map(trimmedOf);
    const listed = roles.split(",").map(trimmedOf);
    if (name === "" || listed.includes("") || more.length > 0 || rolesByProgram.has(name)) {
      throw new Error(
        `${variable} must name each program once, with its roles, such as approval-robot=LEAD;importer=STAFF,LEAD`,
      );
    }
    rolesByProgram.set(name, new Set(listed));
  }
  return rolesByProgram;
};

const trimmedOf = (text: string): string => text.replace(AROUND, "");
