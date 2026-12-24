import { workerData } from "node:worker_threads";
import { recordDecision } from "../src/archive.ts";
import { directoryFiles } from "../src/archive-files.ts";
import { decisionOf, lineOf } from "./archive-lines.ts";

/** One writer of the test of two writers: it waits for the other at the barrier, then records into each folder. */
const { line, folders, barrier } = workerData as {
  line: string;
  folders: string[];
  barrier: SharedArrayBuffer;
};
const waiting = new Int32Array(barrier);
Atomics.add(waiting, 0, 1);
Atomics.notify(waiting, 0);
while (Atomics.load(waiting, 0) < 2) {
  Atomics.wait(waiting, 0, 1);
}
const decision = decisionOf(lineOf(line));
const answers = folders.map((folder) => {
  try {
    return recordDecision(directoryFiles(folder), decision);
  } catch (failure) {
    return `refused: ${String(failure)}`;
  }
});
(await import("node:worker_threads")).parentPort?.postMessage(answers);
