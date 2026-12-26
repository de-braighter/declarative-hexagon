/** How a file is read, as the Java build reads files of its kind. */
export interface Reading {
  /** Whether a key twice at one place refuses the file; otherwise the last one counts. */
  readonly isStrict: boolean;
  /** Whether an alias stands for what its anchor holds; otherwise for the anchor's name, as Jackson reads it. */
  readonly expandsAliases: boolean;
  /** Whether a decimal is a BigDecimal, as Jackson holds it with USE_BIG_DECIMAL_FOR_FLOATS; otherwise a double. */
  readonly holdsDecimalsExactly: boolean;
  /**
   * Whether a tag, such as !!str, an alias as a key, or a line broken by U+0085, U+2028 or U+2029 refuses the file,
   * which the readers of YAML 1.1 and 1.2 read apart and the Java build refuses for that reason.
   */
  readonly refusesWhatVersionsReadApart?: boolean;
}

/** A contract of OpenAPI: strict, and an alias stands for what it names. */
export const CONTRACT: Reading = {
  isStrict: true,
  expandsAliases: true,
  holdsDecimalsExactly: true,
  refusesWhatVersionsReadApart: true,
};
/** A weave file: strict, and an alias is the name of its anchor. */
export const WEAVE: Reading = {
  isStrict: true,
  expandsAliases: false,
  holdsDecimalsExactly: true,
  refusesWhatVersionsReadApart: true,
};
/** A file of invented persons, read as a weave file before the Java build refused what the versions read apart. */
export const PERSONS: Reading = { isStrict: true, expandsAliases: false, holdsDecimalsExactly: true };
/** A file of scenarios: strict, and an alias is the name of its anchor, as Java's Scenarios reads it. */
export const SCENARIOS: Reading = { isStrict: true, expandsAliases: false, holdsDecimalsExactly: true };
/** A contract of AsyncAPI: of a key twice the last counts, and an alias is the name of its anchor. */
export const MESSAGES: Reading = {
  isStrict: false,
  expandsAliases: false,
  holdsDecimalsExactly: false,
  refusesWhatVersionsReadApart: true,
};
/** A file of migrations: strict, and an alias is the name of its anchor, as the Java build's own YAMLMapper reads it. */
export const MIGRATIONS: Reading = { isStrict: true, expandsAliases: false, holdsDecimalsExactly: true };
