import { type Due, latestDueDateOf, operationNamed, type Resource } from "@de-braighter/hexagon-core";
import { type FindDue, HttpStatus, Problem, type Store, type UseCases } from "@de-braighter/hexagon-flow";
import { asCall } from "./calls-under-way.ts";
import type { Today } from "./today.ts";

/** How often the application looks for what is due, in milliseconds. */
const ROUND_MILLISECONDS = 60_000;

/** How many items are read at once. */
const MOST_AT_ONCE = 100;

/** An action that the application does by itself, with what it needs for that. */
interface DueAction {
  /** What is done, such as /bills remind, as a message names its receiver. */
  readonly name: string;
  readonly due: Due;
  readonly find: (latest: string, behind: string) => ReturnType<FindDue>;
  readonly act: (id: string) => Promise<unknown>;
}

/** The actions of an application that are due by themselves. */
export interface DueRounds {
  /** Takes the actions of a resource into the rounds. */
  add(resource: Resource, store: Store, useCases: UseCases): void;
  /** Does the first round, and then one each minute. It ends with the round, so that whoever calls next finds its work done. */
  start(): Promise<void>;
  /** Ends the action under way and begins no other. */
  stop(): Promise<void>;
}

/**
 * Looks each minute for the items whose actions are due, and calls the actions as a message would. Nobody calls them,
 * so no role is asked for. An action leads out of its states, which keeps a second instance from doing it again. What
 * fails stays due and is tried again in the next round; the log hears of it once.
 */
export const dueRoundsOf = (today: Today, says: (line: string) => void): DueRounds => {
  const actions: DueAction[] = [];
  let failedBefore: ReadonlySet<string> = new Set();
  let underWay: Promise<void> | undefined;
  let everyRound: NodeJS.Timeout | undefined;
  let isStopped = false;

  const round = async (): Promise<void> => {
    const failed = new Set<string>();
    const tell = (failure: string): void => {
      if (!failedBefore.has(failure)) {
        says(failure);
      }
      failed.add(failure);
    };
    for (const action of actions) {
      await doAll(action, today(), tell, () => isStopped).catch((error: unknown) =>
        tell(`What is due for ${action.name} cannot be found now: ${wordsOf(error)}`),
      );
    }
    failedBefore = failed;
  };
  const wake = (): Promise<void> => {
    underWay ??= round().finally(() => {
      underWay = undefined;
    });
    return underWay;
  };
  return {
    add: (resource, store, useCases) => actions.push(...dueActionsOf(resource, store, useCases)),
    start: async () => {
      if (actions.length > 0) {
        everyRound = setInterval(() => void wake(), ROUND_MILLISECONDS).unref();
        await wake();
      }
    },
    stop: async () => {
      isStopped = true;
      clearInterval(everyRound);
      await underWay;
    },
  };
};

const dueActionsOf = (resource: Resource, store: Store, useCases: UseCases): readonly DueAction[] =>
  [...resource.actions].flatMap(([action, { due, from }]) => {
    const { act } = useCases;
    const { findDue } = store;
    const { path, state } = resource;
    if (due === undefined) {
      return [];
    }
    // The declarations and the checks of the start have refused an action of any other resource.
    if (act === undefined || findDue === undefined || state === undefined) {
      throw new Error(`${path}: nothing finds the items for which '${action}' is due`);
    }
    return [
      {
        name: `${path} ${action}`,
        due,
        find: (latest, behind) =>
          findDue({ state, states: from, date: due.date, latest, behind, limit: MOST_AT_ONCE }),
        act: (id) => act({ operation: operationNamed(action), id }),
      },
    ];
  });

/** Does the action with every item for which it is due on this day. */
const doAll = async (
  { name, due, find, act }: DueAction,
  today: string,
  tell: (failure: string) => void,
  isStopped: () => boolean,
): Promise<void> => {
  const latest = latestDueDateOf(due, today);
  let ids = await find(latest, "");
  while (ids.length > 0) {
    for (const id of ids) {
      if (isStopped()) {
        return;
      }
      await asCall(() => act(id), name).catch((error: unknown) => {
        if (!isDoneMeanwhile(error)) {
          tell(`${name} is due for ${id}, but it failed: ${wordsOf(error)}`);
        }
      });
    }
    ids = ids.length < MOST_AT_ONCE ? [] : await find(latest, ids.at(-1) ?? "");
  }
};

/** Another instance or a person was faster, or has removed the item. If the item is still due, the next round finds it. */
const isDoneMeanwhile = (error: unknown): boolean =>
  error instanceof Problem && (error.status === HttpStatus.conflict || error.status === HttpStatus.notFound);

const wordsOf = (error: unknown): string => (error instanceof Error ? error.message : String(error));
