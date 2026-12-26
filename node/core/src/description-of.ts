import { listText } from "./contract-document.ts";
import type { Declarations } from "./declarations.ts";
import {
  type Description,
  type Gathered,
  gatheredOf,
  isRequired,
  type Need,
  type Sent,
} from "./description.ts";
import { sortedOf } from "./sorted.ts";

/** Describes a weave file from its declarations and the descriptions of its parts; what does not fit goes to problems. */
export const descriptionOf = (
  declarations: Declarations,
  parts: ReadonlyMap<string, Description>,
  problems: string[],
): Description => {
  const gathered = gatheredOf(declarations, parts);
  // What the weave file fills is open no more, so nobody further out can fill it a second time.
  for (const place of declarations.set.keys()) {
    if (!gathered.open.delete(place)) {
      problems.push(`set: there is no open place '${place}', open are ${listText(sortedOf(gathered.open))}`);
    }
  }
  // A contract has no inside, so there is nothing to bring.
  if (declarations.isContract) {
    if (declarations.set.size > 0) {
      problems.push("set: a contract has no inside, so it has no place to fill");
    }
    gathered.open.clear();
  }
  const { wired, needs } = connectionsOf(gathered);
  const description: Description = {
    calls: gathered.calls,
    sends: new Set(gathered.sent.map((one) => one.address)),
    needs,
    wired,
    hidden: gathered.hidden,
    open: gathered.open,
    messages: gathered.messages,
  };
  hide(description, declarations.hide, problems);
  return description;
};

/** A message sent inside reaches whoever receives it inside, so nobody outside has to bring it. */
const connectionsOf = (gathered: Gathered): { wired: string[]; needs: Need[] } => {
  const wired: string[] = [];
  const needs: Need[] = [];
  for (const need of gathered.received) {
    const senders = gathered.sent.filter((one) => one.address === need.address && !isOwn(one, need));
    wired.push(...senders.map((sender) => `${sender.by} -> ${need.address} -> ${need.by}`));
    if (senders.length === 0) {
      needs.push(need);
    }
  }
  return { wired, needs };
};

const isAddress = (entry: string): boolean => !entry.startsWith("/") && !entry.includes(" ");

const isHiddenBy = (call: string, entry: string): boolean => {
  const path = call.slice(call.indexOf(" ") + 1);
  return call === entry || path === entry || path.startsWith(`${entry}/`);
};

/** Calls first, so that a message is judged by the calls that are left. */
const hide = (description: Description, entries: readonly string[], problems: string[]): void => {
  for (const entry of entries.filter((one) => !isAddress(one))) {
    const hiddenCalls = sortedOf(description.calls).filter((call) => isHiddenBy(call, entry));
    if (hiddenCalls.length === 0) {
      problems.push(`hide: '${entry}' matches no call`);
    }
    for (const call of hiddenCalls) {
      description.calls.delete(call);
      description.hidden.add(call);
    }
  }
  for (const address of entries.filter(isAddress)) {
    hideMessage(description, address, problems);
  }
};

const hideMessage = (description: Description, address: string, problems: string[]): void => {
  const hiddenNeeds = description.needs.filter((need) => need.address === address);
  if (!description.sends.delete(address) && hiddenNeeds.length === 0) {
    problems.push(`hide: '${address}' matches no message`);
  }
  for (const need of hiddenNeeds.filter((one) => isRequired(description, one))) {
    problems.push(`hide: '${address}' is hidden, but ${need.by} needs it and nobody inside sends it`);
  }
  description.needs.splice(
    0,
    description.needs.length,
    ...description.needs.filter((need) => !hiddenNeeds.includes(need)),
  );
};

/**
 * Whether the message is the receiver's own: sent by the resource that receives it, or by the part it lies in.
 * A resource's own message never feeds it, and a part has judged that already, so one level up it holds too.
 */
const isOwn = (sent: Sent, need: Need): boolean => need.by === sent.by || need.by.startsWith(`${sent.by} `);
