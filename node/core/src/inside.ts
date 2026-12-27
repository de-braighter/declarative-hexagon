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
export const insideAddressesOf = (
  application: ReadApplication,
  aroundAddressesByAddress: ReadonlyMap<string, string>,
): ReadonlyMap<string, string> => {
  const { basename, dirname } = application.files.paths;
  const folder = basename(dirname(application.file));
  const scope = folder === "" ? NO_FOLDER : folder;
  const insideAddressesByAddress = new Map(aroundAddressesByAddress);
  for (const entry of application.declarations.hide) {
    if (!entry.startsWith("/") && !entry.includes(" ")) {
      insideAddressesByAddress.set(entry, `${scope}.inside.${entry}`);
    }
  }
  return insideAddressesByAddress;
};

/** The resource with the addresses it receives on and sends to as they travel inside. */
export const resourceInsideOf = (
  resource: Resource,
  insideAddressesByAddress: ReadonlyMap<string, string>,
): Resource => {
  if (insideAddressesByAddress.size === 0) {
    return resource;
  }
  const addressOf = (address: string): string => insideAddressesByAddress.get(address) ?? address;
  return {
    ...resource,
    receive: new Map([...resource.receive].map(([address, does]) => [addressOf(address), does])),
    send: new Map([...resource.send].map(([operation, address]) => [operation, addressOf(address)])),
  };
};

/** The channels of a contract by the addresses under which their messages travel. */
export const channelsInsideOf = (
  channels: ReadonlyMap<string, Channel>,
  insideAddressesByAddress: ReadonlyMap<string, string>,
): ReadonlyMap<string, Channel> =>
  new Map(
    [...channels].map(([address, channel]) => [insideAddressesByAddress.get(address) ?? address, channel]),
  );
