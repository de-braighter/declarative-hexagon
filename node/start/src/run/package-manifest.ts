import {
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  Unreadable,
  WEAVE,
  yamlOfText,
} from "@de-braighter/hexagon-core";

/** What a package says of itself in its package.yaml. */
export interface Manifest {
  readonly name: string;
  /** The version of the application, such as 1.5.0. */
  readonly version: string;
  /** The version of this project that the package was checked with, as major.minor. */
  readonly hexagon: string;
  /** Whether agents find the application at /mcp. */
  readonly agents: boolean;
}

/** The members of a package.yaml. */
const Member = { name: "name", version: "version", hexagon: "hexagon", agents: "agents" } as const;
type Member = (typeof Member)[keyof typeof Member];

/** The form of a member that is a text, and the words that name a wrong one. */
interface TextForm {
  readonly member: Member;
  readonly pattern: RegExp;
  readonly words: string;
}

const TEXT_FORMS: readonly TextForm[] = [
  {
    member: Member.name,
    pattern: /^[a-z][a-z0-9]*(-[a-z0-9]+)*$/,
    words: "name must be small letters, digits and hyphens, such as book-shop",
  },
  {
    member: Member.version,
    pattern: /^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(-[0-9A-Za-z-]+(\.[0-9A-Za-z-]+)*)?$/,
    words: "version must have three numbers, such as 1.5.0",
  },
  {
    member: Member.hexagon,
    pattern: /^(0|[1-9]\d*)\.(0|[1-9]\d*)$/,
    words: 'hexagon must be two numbers in quotes, such as "0.1"',
  },
];

const KNOWN_MEMBERS: ReadonlySet<string> = new Set(Object.values(Member));

/** The manifest of a package.yaml, or everything that is wrong with it. */
export const manifestOfText = (
  text: string,
  ownVersion: string,
): { readonly manifest: Manifest } | { readonly problems: readonly string[] } => {
  const content = contentOf(text);
  if (content === undefined) {
    return { problems: ["the file cannot be read as YAML"] };
  }
  const problems = manifestProblemsOf(content);
  if (problems.length > 0) {
    return { problems };
  }
  const manifest = manifestOf(content);
  const versionProblem = versionProblemOf(manifest.hexagon, ownVersion);
  return versionProblem === undefined ? { manifest } : { problems: [versionProblem] };
};

const contentOf = (text: string): Json | undefined => {
  try {
    return yamlOfText(text, "package.yaml", WEAVE);
  } catch (error) {
    if (error instanceof Unreadable) {
      return undefined;
    }
    throw error;
  }
};

/** Everything that is wrong with the content of a package.yaml, none where it is right. */
const manifestProblemsOf = (content: Json): readonly string[] => {
  if (!isObject(content)) {
    return ["the file must hold name, version and hexagon"];
  }
  const agents = memberOf(content, Member.agents);
  return [
    ...TEXT_FORMS.flatMap((form) => textProblemsOf(content, form)),
    ...(agents === undefined || typeof agents === "boolean" ? [] : ["agents must be true or false"]),
    ...Object.keys(content)
      .filter((member) => !KNOWN_MEMBERS.has(member))
      .map((member) => `${member} is unknown, known are ${[...KNOWN_MEMBERS].join(", ")}`),
  ];
};

const textProblemsOf = (content: JsonObject, form: TextForm): readonly string[] => {
  const value = memberOf(content, form.member);
  if (value === undefined || value === null) {
    return [`${form.member} is missing`];
  }
  return typeof value === "string" && form.pattern.test(value) ? [] : [form.words];
};

/** The manifest of a content without problems. */
const manifestOf = (content: Json): Manifest => ({
  name: String(memberOf(content, Member.name)),
  version: String(memberOf(content, Member.version)),
  hexagon: String(memberOf(content, Member.hexagon)),
  agents: memberOf(content, Member.agents) === true,
});

/** The words why a build of this version does not run a package that was checked with another, if it does not. */
const versionProblemOf = (asked: string, own: string): string | undefined => {
  const [askedMajor = 0, askedMinor = 0] = asked.split(".").map(Number);
  const [ownMajor = 0, ownMinor = 0] = own.split(".").map(Number);
  // Before 1.0, every minor version may change what a package can rely on.
  const isMinorServed = ownMajor === 0 ? askedMinor === ownMinor : askedMinor <= ownMinor;
  return askedMajor === ownMajor && isMinorServed
    ? undefined
    : `the package asks for version ${asked} of Declarative Hexagon, and this is ${ownMajor}.${ownMinor}`;
};
