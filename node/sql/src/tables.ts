import type { Resource } from "@de-braighter/hexagon-core";
import { checkEveryRow, completeVisits, runChange } from "./change.ts";
import { isSettled } from "./change-settled.ts";
import { type ChangeState, changeStateOf } from "./change-state.ts";
import type { Query } from "./connections.ts";
import type { Entry } from "./migrations-file.ts";
import { type Made, madeOf, makeRecord } from "./record.ts";
import { statementsOf } from "./statements.ts";
import { isCompletingOwn, isMarked, isVisit, markVisit, visitProblemsOf } from "./visit.ts";

const STILL_RUNS =
  "The contract asks something else of the data, and another instance of the application still runs. Stop it first";

/**
 * Brings the tables to what the contract and the migrations ask for, as the Java build's OwnTables.follow does,
 * inside the open transaction of the start. Answers the record afterwards, or undefined with the problems. What is
 * worth knowing goes to `says`, which the start tells once it keeps the change.
 * @param running the lock that an instance holds while it runs
 */
export const followContract = async (
  query: Query,
  resources: readonly Resource[],
  entries: readonly Entry[],
  problems: string[],
  says: (line: string) => void,
  running: string,
): Promise<Made | undefined> => {
  await makeRecord(query);
  const made = await madeOf(query);
  const change = changeStateOf(statementsOf(query), made, resources, problems, says);
  if (isVisit(made, entries)) {
    await visit(change, entries, running);
    return problems.length > 0 ? undefined : madeOf(query);
  }
  if (isSettled(made, entries, resources)) {
    return made;
  }
  if (!(await isRunningLocked(query, running))) {
    problems.push(STILL_RUNS);
    return undefined;
  }
  await runChange(change, entries);
  return problems.length > 0 ? undefined : madeOf(query);
};

const isRunningLocked = async (query: Query, running: string): Promise<boolean> => {
  const [lock] = await query(`select pg_try_advisory_xact_lock(${running}) as locked`);
  return lock?.locked === true;
};

/** An older version changes no table. The first instance marks what it does not have. */
const visit = async (change: ChangeState, entries: readonly Entry[], running: string): Promise<void> => {
  const { made, problems } = change;
  problems.push(...(await visitProblemsOf(change, entries)));
  if (problems.length > 0 || (isMarked(made, entries) && !isCompletingOwn(made, entries))) {
    return;
  }
  if (!(await isRunningLocked(change.statements.query, running))) {
    problems.push(STILL_RUNS);
    return;
  }
  // What an even older version wrote since the entries that this one has, this one completes before it starts.
  await completeVisits(change, entries);
  if (problems.length > 0) {
    return;
  }
  await checkEveryRow(change);
  if (problems.length > 0) {
    return;
  }
  change.says(await markVisit(change, entries));
};
