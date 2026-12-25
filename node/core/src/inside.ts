import { basename, dirname } from "node:path";
import type { ReadApplication } from "./application.ts";
import type { Channel } from "./channels.ts";
import type { Resource } from "./resource.ts";

/** The scope of the messages of a file that has no folder of its own name, as Java names it. */
const NO_FOLDER = "application";

/**
 * The addresses under which the messages that a file hides travel, by the address in its contract, beside the
 * ones that the files around it hide. A hidden message travels under a name of the application's own, so nobody
 * outside hears it and nobody outside can send it.
 */
export const insideOf = (
  application: ReadApplication,
  around: ReadonlyMap<string, string>,
): ReadonlyMap<string, string> => {
  const folder = basename(dirname(application.file));
  const scope = folder === "" ? NO_FOLDER : folder;
  const inside = new Map(around);
  for (const entry of application.declarations.hide) {
    if (!entry.startsWith("/") && !entry.includes(" ")) {
      inside.set(entry, `${scope}.inside.${entry}`);
    }
  }
  return inside;
};

/** The resource with the addresses it receives on and sends to as they travel inside. */
export const resourceOn = (resource: Resource, inside: ReadonlyMap<string, string>): Resource => {
  if (inside.size === 0) {
    return resource;
  }
  const addressOf = (address: string): string => inside.get(address) ?? address;
  return {
    ...resource,
    receive: new Map([...resource.receive].map(([address, does]) => [addressOf(address), does])),
    send: new Map([...resource.send].map(([operation, address]) => [operation, addressOf(address)])),
  };
};

/** The channels of a contract by the addresses under which their messages travel. */
export const channelsOn = (
  channels: ReadonlyMap<string, Channel>,
  inside: ReadonlyMap<string, string>,
): ReadonlyMap<string, Channel> =>
  new Map([...channels].map(([address, channel]) => [inside.get(address) ?? address, channel]));
