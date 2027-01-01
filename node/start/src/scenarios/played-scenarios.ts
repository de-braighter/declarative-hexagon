import type { Resource } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import type { Audit } from "@de-braighter/hexagon-flow";
import { memoryBrokerOf } from "@de-braighter/hexagon-messages";
import { endpointOf, type SignIn } from "@de-braighter/hexagon-rest";
import { DatabaseKind } from "@de-braighter/hexagon-sql";
import { raise } from "../checked-application.ts";
import { codeOf } from "../code.ts";
import { personNamed } from "../invented-persons.ts";
import { OFFERS } from "../offers.ts";
import type { RolesByName } from "../persons-file.ts";
import { type ServedApplication, servedApplicationOf } from "../weave.ts";
import { scenariosOf } from "./checked-scenarios.ts";
import { scenarioFileOf } from "./scenario-file.ts";
import { PERSON_HEADER } from "./step-request.ts";
import { Visit } from "./visit.ts";

/** Which scenarios to play, and with which application. */
export interface ScenarioOptions {
  /** The file of the scenarios, in the form of schema/scenarios.schema.json. */
  readonly scenarios: string;
  /** The weave file of the application. */
  readonly weave: string;
  /** The modules of the handwritten code: a file for the outermost weave file, or part=file. */
  readonly code?: readonly string[];
  /** Takes the entry of each change, so that the scenarios run as an application with an audit does. */
  readonly audit?: Audit;
}

/** What came of a scenario: its first failure, or none where the application keeps what it promises. */
export interface ScenarioResult {
  readonly scenario: string;
  readonly failure?: string;
}

/** As in Java, a part has scenarios of its own, and the whole has none. */
const COMPOSED = "an application made of others has no scenarios yet. Those of its parts run for each part";

/**
 * Plays every scenario by requests, each with an application of its own, which keeps its data in memory. Throws what
 * is wrong with the files before the first step.
 */
export const playedScenariosOf = async (options: ScenarioOptions): Promise<readonly ScenarioResult[]> => {
  const file = scenarioFileOf(options.scenarios);
  // A store of a module may keep real items, and each scenario promises an empty application in memory.
  const { hooksByName, hooksByPart } = await codeOf(options.code ?? []);
  const code = { hooksByName, hooksByPart };
  const start = (): Promise<ServedApplication> =>
    servedApplicationOf(
      diskFileOf(options.weave),
      memoryBrokerOf(),
      { kind: DatabaseKind.memory },
      sayNothing,
      code,
      file.persons === undefined ? undefined : signInOf(file.persons),
      undefined,
      undefined,
      // A scenario brings persons of its own, whichever sign-in the application has where it runs.
      OFFERS,
      { audit: options.audit },
    );
  const scenarios = await startAndUse(start, async (application) => {
    if (application.isComposed) {
      raise(options.weave, [COMPOSED]);
    }
    return scenariosOf(file, resourcesOf(application));
  });
  const results: ScenarioResult[] = [];
  for (const { name, steps } of scenarios) {
    const failure = await startAndUse(start, (application) =>
      new Visit(endpointOf(application.gate, application)).failureOf(steps),
    );
    results.push(failure === undefined ? { scenario: name } : { scenario: name, failure });
  }
  return results;
};

const sayNothing = (): void => undefined;

const resourcesOf = (application: ServedApplication): ReadonlyMap<string, Resource> =>
  new Map([...application.servedByPath].map(([path, { resource }]) => [path, resource]));

/** The person that a step names by a header. Without a port, nobody but a visit can send it. */
const signInOf = (persons: RolesByName): SignIn => ({
  paths: new Set(),
  personOf: (request) => personNamed(persons, request.headers.get(PERSON_HEADER)),
  answerOf: () => {
    throw new Error("The persons of the scenarios have no page to sign in at");
  },
});

/** Uses an application that nobody else uses, and ends it whatever comes of it. */
const startAndUse = async <Answered>(
  start: () => Promise<ServedApplication>,
  use: (application: ServedApplication) => Promise<Answered>,
): Promise<Answered> => {
  const application = await start();
  try {
    return await use(application);
  } finally {
    await application.close();
  }
};
